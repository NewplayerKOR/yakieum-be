package com.yakieum.domain.notification.scheduler;

import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.NotificationHistoryService;
import com.yakieum.domain.notification.service.SchedulerLockManager;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 자정 일일 복약 기록 선생성, 1분 주기 정시·Snooze 알림 및 미복용({@code MISSED}) 판정,
 * 03:00 KST 만료 알림 이력 정리, 09:00 KST 저재고 알림을 수행하는 Spring 내장 스케줄러이다.
 *
 * <p>{@code SchedulingConfig}의 {@code yakieum.scheduling.enabled} 조건부 설정으로 {@code @EnableScheduling}이
 * 활성화될 때만 주기 실행된다. 운영({@code prod}, Cloud Run) 환경에서는 기본값이 {@code false}이므로
 * 내장 타이머를 끄고 GCP Cloud Scheduler가 {@code /api/internal/scheduler/**} HTTP 트리거를 호출해
 * Upstash Redis Smart Gate와 Fail-Open 분산 락을 결합해 실행한다. 이때 이 클래스에 정의된
 * {@code LOCK_*} 분산 락 키 상수를 내부 트리거 컨트롤러와 공유해 중복 실행을 일관되게 차단한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IntakeReminderScheduler {

	// 내장 @Scheduled 경로와 서버리스 HTTP 트리거(InternalSchedulerController)가 공유하는 분산 락 키 상수이다.
	public static final String LOCK_DAILY_MATERIALIZE = "lock:scheduler:daily-materialize";
	public static final String LOCK_INTAKE_REMINDER = "lock:scheduler:intake-reminder";
	public static final String LOCK_NOTIFICATION_LOG_CLEANUP = "lock:scheduler:notification-log-cleanup";
	public static final String LOCK_LOW_STOCK_ALERT = "lock:scheduler:low-stock-alert";

	private static final ZoneId KST_ZONE = ZoneId.of("Asia/Seoul");
	private static final Duration DAILY_LOCK_TTL = Duration.ofMinutes(5);
	// 1분(60초) 주기보다 짧은 50초로 설정해 비정상 해제 실패 시에도 다음 분 실행이 막히지 않도록 한다.
	private static final Duration REMINDER_LOCK_TTL = Duration.ofSeconds(50);
	private static final Duration CLEANUP_LOCK_TTL = Duration.ofMinutes(5);
	private static final Duration LOW_STOCK_LOCK_TTL = Duration.ofMinutes(5);

	private final SchedulerLockManager schedulerLockManager;
	private final IntakeNotificationBatchService batchService;
	private final NotificationHistoryService notificationHistoryService;

	/**
	 * 매일 자정(00:00 KST) 분산 락을 획득한 인스턴스에서 활성 스케줄의 당일 {@code IntakeLog}를 일괄 선생성한다.
	 */
	@Scheduled(cron = "0 0 0 * * *", zone = "Asia/Seoul")
	public void runDailyMaterialize() {
		schedulerLockManager.executeWithLock(
				LOCK_DAILY_MATERIALIZE,
				DAILY_LOCK_TTL,
				() -> batchService.materializeDailyIntakeLogs(OffsetDateTime.now(KST_ZONE))
		);
	}

	/**
	 * 매 분 정각 분산 락을 획득해 정시·Snooze 복약 알림 발송과 유예 시간 경과 미복용({@code MISSED}) 전환을 순차 수행한다.
	 */
	@Scheduled(cron = "0 * * * * *")
	public void runIntakeReminderAndMissedCheck() {
		schedulerLockManager.executeWithLock(
				LOCK_INTAKE_REMINDER,
				REMINDER_LOCK_TTL,
				() -> {
					OffsetDateTime now = OffsetDateTime.now(KST_ZONE);
					batchService.processDueReminders(now);
					batchService.processMissedIntakeLogs(now);
				}
		);
	}

	/**
	 * 매일 03:00 KST에 분산 락을 획득해 30일이 경과한 인앱 알림 이력({@code notification_logs})을 일괄 삭제한다.
	 */
	@Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul")
	public void runNotificationLogCleanup() {
		schedulerLockManager.executeWithLock(
				LOCK_NOTIFICATION_LOG_CLEANUP,
				CLEANUP_LOCK_TTL,
				() -> notificationHistoryService.cleanupExpiredNotifications(OffsetDateTime.now(KST_ZONE))
		);
	}

	/**
	 * 매일 09:00 KST에 분산 락을 획득해 소진 임박 정기 약물({@code daysRemaining <= 3} 또는 {@code lowStockWarning})을
	 * 점검하고 {@code LOW_STOCK_ALERT}를 발송한다.
	 */
	@Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
	public void runLowStockAlerts() {
		schedulerLockManager.executeWithLock(
				LOCK_LOW_STOCK_ALERT,
				LOW_STOCK_LOCK_TTL,
				() -> batchService.processLowStockAlerts(OffsetDateTime.now(KST_ZONE))
		);
	}
}
