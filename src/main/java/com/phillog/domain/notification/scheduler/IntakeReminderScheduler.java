package com.phillog.domain.notification.scheduler;

import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.NotificationHistoryService;
import com.phillog.domain.notification.service.SchedulerLockManager;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 자정 일일 복약 기록 선생성, 1분 주기 정시/Snooze 알림·미복용(MISSED) 판정 및
 * 매일 03:00 KST 30일 경과 인앱 알림 이력 정리 스케줄러.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class IntakeReminderScheduler {

	public static final String LOCK_DAILY_MATERIALIZE = "lock:scheduler:daily-materialize";
	public static final String LOCK_INTAKE_REMINDER = "lock:scheduler:intake-reminder";
	public static final String LOCK_NOTIFICATION_LOG_CLEANUP = "lock:scheduler:notification-log-cleanup";
	public static final String LOCK_LOW_STOCK_ALERT = "lock:scheduler:low-stock-alert";

	private static final ZoneId KST_ZONE = ZoneId.of("Asia/Seoul");
	private static final Duration DAILY_LOCK_TTL = Duration.ofMinutes(5);
	private static final Duration REMINDER_LOCK_TTL = Duration.ofSeconds(50);
	private static final Duration CLEANUP_LOCK_TTL = Duration.ofMinutes(5);
	private static final Duration LOW_STOCK_LOCK_TTL = Duration.ofMinutes(5);

	private final SchedulerLockManager schedulerLockManager;
	private final IntakeNotificationBatchService batchService;
	private final NotificationHistoryService notificationHistoryService;

	/**
	 * 매일 자정(00:00 KST) 활성 스케줄의 당일 IntakeLog를 일괄 선생성한다.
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
	 * 매 분 정각 정시/Snooze 복약 알림 발송 및 유예 시간 경과 미복용(MISSED) 전환을 수행한다.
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
	 * 매일 03:00 KST에 30일이 경과한 인앱 알림 이력(notification_logs)을 일괄 삭제한다.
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
	 * 매일 09:00 KST에 소진 임박 정기 약물(daysRemaining <= 3 또는 lowStockWarning)을 점검해 LOW_STOCK_ALERT를 발송한다.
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
