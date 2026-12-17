package com.yakieum.domain.notification.controller;

import com.yakieum.domain.notification.dto.DailyMaintenanceResponse;
import com.yakieum.domain.notification.dto.LowStockTriggerResponse;
import com.yakieum.domain.notification.dto.SchedulerTickResponse;
import com.yakieum.domain.notification.scheduler.IntakeReminderScheduler;
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.NotificationHistoryService;
import com.yakieum.domain.notification.service.SchedulerDueCacheService;
import com.yakieum.domain.notification.service.SchedulerLockManager;
import com.yakieum.global.common.ApiResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GCP Cloud Scheduler 3개 Job과 1:1 매핑되는 서버리스 내부 스케줄러 HTTP 트리거 컨트롤러이다 (API_SPEC.md 15절).
 *
 * <p>{@code prod} 환경에서 프로세스 내 {@code @Scheduled}를 비활성화({@code SCHEDULING_ENABLED=false})하는 대신
 * 외부 Cloud Scheduler가 {@code /tick}, {@code /daily-maintenance}, {@code /low-stock}을 주기 호출하도록 분리한다.
 * 이 경로의 접근 제어는 {@code SecurityConfig}가 {@code X-Scheduler-Secret} 헤더를 상수 시간 비교로 검증하며,
 * 시크릿 미설정·불일치 시 Fail-Closed(HTTP 403)로 차단한다.
 *
 * <p>유휴 tick 호출 시 DB 커넥션·JPA 트랜잭션을 열지 않고 Redis Smart Gate 판정만으로 즉시 반환해
 * Neon DB 자동 절전을 보호하기 위해 컨트롤러 계층에 {@code @Transactional}을 부여하지 않는다.
 */
@Slf4j
@RestController
@RequestMapping("/api/internal/scheduler")
public class InternalSchedulerController {

	// 1분 주기 tick보다 짧은 50초 TTL을 두어 인스턴스 비정상 종료 시에도 다음 주기까지 락이 고착되지 않게 한다.
	private static final Duration REMINDER_LOCK_TTL = Duration.ofSeconds(50);
	// 일일 배치 소요 시간과 Cloud Scheduler 재시도 간격을 고려한 분산 락 상한(5분)이다.
	private static final Duration DAILY_LOCK_TTL = Duration.ofMinutes(5);
	private static final Duration CLEANUP_LOCK_TTL = Duration.ofMinutes(5);
	private static final Duration LOW_STOCK_LOCK_TTL = Duration.ofMinutes(5);

	private final SchedulerDueCacheService schedulerDueCacheService;
	private final SchedulerLockManager schedulerLockManager;
	private final IntakeNotificationBatchService batchService;
	private final NotificationHistoryService notificationHistoryService;
	private final Clock notificationClock;

	public InternalSchedulerController(
			SchedulerDueCacheService schedulerDueCacheService,
			SchedulerLockManager schedulerLockManager,
			IntakeNotificationBatchService batchService,
			NotificationHistoryService notificationHistoryService,
			@Qualifier("notificationClock") Clock notificationClock
	) {
		this.schedulerDueCacheService = schedulerDueCacheService;
		this.schedulerLockManager = schedulerLockManager;
		this.batchService = batchService;
		this.notificationHistoryService = notificationHistoryService;
		this.notificationClock = notificationClock;
	}

	/**
	 * 매 1분 정시·다시 알림 발송 및 미복용 전환 배치를 트리거한다 ({@code POST /api/internal/scheduler/tick}).
	 *
	 * <p>먼저 Upstash Redis Smart Gate 캐시를 조회해 다음 예정 도래 시각 전이면 DB 접근과 분산 락 획득을
	 * 건너뛰고 {@code skipped=true, lockAcquired=false}로 조기 종료한다.
	 * 도래 시각이 지났거나 캐시가 비어 있으면 Fail-Open 분산 락을 획득해 정시·스누즈 알림 발송,
	 * 미복용(MISSED) 전환, 다음 도래 시각 재계산 및 Smart Gate 캐시 갱신을 순차 수행한다.
	 * 타 인스턴스가 이미 락을 보유 중이면 중복 실행을 건너뛰고 {@code skipped=false, lockAcquired=false}로 응답한다.
	 *
	 * @return Smart Gate 건너뜀 여부, 분산 락 획득 여부, 발송·미복용 처리 건수 및 다음 도래 시각 응답
	 */
	@PostMapping("/tick")
	public ResponseEntity<ApiResponse<SchedulerTickResponse>> triggerTick() {
		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		long nowEpochSec = now.toEpochSecond();

		// 1단계(Smart Gate 조기 종료): 캐시된 다음 도래 시각 전이면 DB 커넥션을 열지 않고 즉시 반환한다.
		OptionalLong cachedNextDue = schedulerDueCacheService.findNextDueEpochSec();
		if (cachedNextDue.isPresent() && nowEpochSec < cachedNextDue.getAsLong()) {
			SchedulerTickResponse skippedResponse = new SchedulerTickResponse(
					true,
					false,
					0,
					0,
					cachedNextDue.getAsLong()
			);
			return ResponseEntity.ok(
					ApiResponse.ok("예정된 알림 도래 전이므로 DB 조회를 건너뛰었습니다.", skippedResponse)
			);
		}

		// 2단계(분산 락 하 배치 실행): 타 인스턴스 중복 실행을 차단하되 Redis 장애 시에는 Fail-Open으로 알림 누락을 방지한다.
		AtomicInteger remindersSent = new AtomicInteger(0);
		AtomicInteger missedCount = new AtomicInteger(0);
		AtomicReference<Long> nextDueEpochSecRef = new AtomicReference<>(null);

		boolean lockAcquired = schedulerLockManager.executeWithLockFailOpen(
				IntakeReminderScheduler.LOCK_INTAKE_REMINDER,
				REMINDER_LOCK_TTL,
				() -> {
					remindersSent.set(batchService.processDueReminders(now));
					missedCount.set(batchService.processMissedIntakeLogs(now));
					OffsetDateTime nextDue = batchService.computeNextDueTime(now);
					Long nextEpoch = nextDue != null ? nextDue.toEpochSecond() : null;
					nextDueEpochSecRef.set(nextEpoch);
					schedulerDueCacheService.cacheNextDueEpochSec(nextEpoch, nowEpochSec);
				}
		);

		SchedulerTickResponse response = new SchedulerTickResponse(
				false,
				lockAcquired,
				remindersSent.get(),
				missedCount.get(),
				nextDueEpochSecRef.get()
		);
		return ResponseEntity.ok(
				ApiResponse.ok("정시·다시 알림 및 미복용 점검 배치를 실행했습니다.", response)
		);
	}

	/**
	 * 매일 00:01 KST 일일 복약 기록 선생성 및 30일 경과 인앱 알림 이력 정리를 트리거한다
	 * ({@code POST /api/internal/scheduler/daily-maintenance}).
	 *
	 * <p>당일 복약 기록 선생성과 만료 알림 이력 정리는 각각 독립된 Fail-Open 분산 락으로 보호해
	 * 한 작업의 락 경합이 다른 작업에 영향을 주지 않도록 분리한다. 실행 직후에는 새로 생성된 당일 스케줄이
	 * 기존 캐시에 가려지지 않도록 Smart Gate 캐시를 반드시 무효화한다.
	 *
	 * @return 선생성된 복약 기록 건수와 정리된 만료 알림 이력 건수 응답
	 */
	@PostMapping("/daily-maintenance")
	public ResponseEntity<ApiResponse<DailyMaintenanceResponse>> triggerDailyMaintenance() {
		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		AtomicInteger materializedCount = new AtomicInteger(0);
		AtomicInteger cleanedCount = new AtomicInteger(0);

		// 1단계: 당일 활성 스케줄의 PENDING 복약 기록을 분산 락 하에 선생성한다.
		schedulerLockManager.executeWithLockFailOpen(
				IntakeReminderScheduler.LOCK_DAILY_MATERIALIZE,
				DAILY_LOCK_TTL,
				() -> materializedCount.set(batchService.materializeDailyIntakeLogs(now))
		);

		// 2단계: 30일 보관 주기가 경과한 인앱 알림 이력을 분산 락 하에 일괄 정리한다.
		schedulerLockManager.executeWithLockFailOpen(
				IntakeReminderScheduler.LOCK_NOTIFICATION_LOG_CLEANUP,
				CLEANUP_LOCK_TTL,
				() -> cleanedCount.set(notificationHistoryService.cleanupExpiredNotifications(now))
		);

		// 3단계: 신규 선생성된 당일 복약 일정이 다음 tick에서 즉시 반영되도록 Smart Gate 캐시를 무효화한다.
		schedulerDueCacheService.invalidate();

		DailyMaintenanceResponse response = new DailyMaintenanceResponse(
				materializedCount.get(),
				cleanedCount.get()
		);
		return ResponseEntity.ok(
				ApiResponse.ok("일일 복약 기록 선생성 및 만료 알림 이력 정리를 완료했습니다.", response)
		);
	}

	/**
	 * 매일 09:00 KST 약물 소진 임박 알림 배치를 트리거한다 ({@code POST /api/internal/scheduler/low-stock}).
	 *
	 * <p>Fail-Open 분산 락으로 중복 발송을 방지하며, 타 인스턴스가 이미 락을 보유 중이면
	 * 배치를 건너뛰고 {@code lockAcquired=false, alertCount=0}으로 응답한다.
	 *
	 * @return 분산 락 획득 여부와 발송된 소진 임박 알림 건수 응답
	 */
	@PostMapping("/low-stock")
	public ResponseEntity<ApiResponse<LowStockTriggerResponse>> triggerLowStockAlerts() {
		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		AtomicInteger alertCount = new AtomicInteger(0);

		boolean lockAcquired = schedulerLockManager.executeWithLockFailOpen(
				IntakeReminderScheduler.LOCK_LOW_STOCK_ALERT,
				LOW_STOCK_LOCK_TTL,
				() -> alertCount.set(batchService.processLowStockAlerts(now))
		);

		LowStockTriggerResponse response = new LowStockTriggerResponse(lockAcquired, alertCount.get());
		return ResponseEntity.ok(ApiResponse.ok("소진 임박 알림 배치를 실행했습니다.", response));
	}
}
