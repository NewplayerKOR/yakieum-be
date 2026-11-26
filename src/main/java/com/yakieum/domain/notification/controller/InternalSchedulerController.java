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
 * GCP Cloud Scheduler 무료 3 Job과 1:1 매핑되는 서버리스 내부 스케줄러 HTTP 트리거 컨트롤러 (API_SPEC.md 15절).
 *
 * <p>유휴 tick 호출 시 DB 커넥션·JPA 트랜잭션을 열지 않고 Redis Smart Gate 판정만으로 즉시 반환하기 위해
 * 컨트롤러 계층에 @Transactional을 부여하지 않는다.
 */
@Slf4j
@RestController
@RequestMapping("/api/internal/scheduler")
public class InternalSchedulerController {

	private static final Duration REMINDER_LOCK_TTL = Duration.ofSeconds(50);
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
	 * 매 1분 정시·다시 알림 발송 및 미복용 전환 트리거 (POST /api/internal/scheduler/tick).
	 */
	@PostMapping("/tick")
	public ResponseEntity<ApiResponse<SchedulerTickResponse>> triggerTick() {
		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		long nowEpochSec = now.toEpochSecond();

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
	 * 매일 00:01 KST 일일 복약 기록 선생성 및 30일 경과 알림 이력 정리 트리거 (POST /api/internal/scheduler/daily-maintenance).
	 */
	@PostMapping("/daily-maintenance")
	public ResponseEntity<ApiResponse<DailyMaintenanceResponse>> triggerDailyMaintenance() {
		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		AtomicInteger materializedCount = new AtomicInteger(0);
		AtomicInteger cleanedCount = new AtomicInteger(0);

		schedulerLockManager.executeWithLockFailOpen(
				IntakeReminderScheduler.LOCK_DAILY_MATERIALIZE,
				DAILY_LOCK_TTL,
				() -> materializedCount.set(batchService.materializeDailyIntakeLogs(now))
		);

		schedulerLockManager.executeWithLockFailOpen(
				IntakeReminderScheduler.LOCK_NOTIFICATION_LOG_CLEANUP,
				CLEANUP_LOCK_TTL,
				() -> cleanedCount.set(notificationHistoryService.cleanupExpiredNotifications(now))
		);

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
	 * 매일 09:00 KST 약물 소진 임박 알림 트리거 (POST /api/internal/scheduler/low-stock).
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
