package com.phillog.domain.notification.service;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.schedule.service.ScheduleTimeCalculator;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자정 일일 복약 기록 선생성, 정시/Snooze 복약 알림 발송,
 * 유예 시간 경과 미복용(MISSED) 자동 전환 및 보호자 케어 알림 배치 서비스.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntakeNotificationBatchService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final int ON_TIME_LOOKBACK_MINUTES = 15;

	private final IntakeScheduleRepository intakeScheduleRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final ProfileShareRepository profileShareRepository;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final WebPushNotificationService webPushNotificationService;

	/**
	 * 활성화된 모든 스케줄을 기준으로 당일 유효한 IntakeLog(PENDING)를 일괄 선생성한다.
	 */
	@Transactional
	public int materializeDailyIntakeLogs(OffsetDateTime now) {
		List<IntakeSchedule> activeSchedules = intakeScheduleRepository.findAllActiveWithProfileAndMedication();
		if (activeSchedules.isEmpty()) {
			return 0;
		}

		List<IntakeLog> newLogs = new ArrayList<>();
		for (IntakeSchedule schedule : activeSchedules) {
			Profile profile = schedule.getProfile();
			ZoneId zoneId = resolveZoneId(profile);
			LocalDate targetDate = now.atZoneSameInstant(zoneId).toLocalDate();

			if (!scheduleTimeCalculator.isScheduledOnDate(schedule, targetDate)) {
				continue;
			}
			if (intakeLogRepository.existsByScheduleIdAndScheduledDate(schedule.getId(), targetDate)) {
				continue;
			}

			OffsetDateTime scheduledDateTime = ZonedDateTime
					.of(targetDate, schedule.getPlannedTime(), zoneId)
					.toOffsetDateTime();

			newLogs.add(IntakeLog.builder()
					.schedule(schedule)
					.profile(profile)
					.medication(schedule.getMedication())
					.scheduledDate(targetDate)
					.scheduledDateTime(scheduledDateTime)
					.status(IntakeStatus.PENDING)
					.build());
		}

		if (!newLogs.isEmpty()) {
			intakeLogRepository.saveAll(newLogs);
			log.info("일일 복약 기록 {}건을 선생성했습니다.", newLogs.size());
		}
		return newLogs.size();
	}

	/**
	 * 정시 복약 알림(PENDING) 및 다시 알림(SNOOZED) 도래 대상을 조회하여 Web Push를 비동기 발송한다.
	 */
	@Transactional
	public int processDueReminders(OffsetDateTime now) {
		int sentCount = 0;

		List<IntakeLog> onTimeLogs = intakeLogRepository.findPendingDueForReminder(
				now.minusMinutes(ON_TIME_LOOKBACK_MINUTES),
				now
		);
		for (IntakeLog intakeLog : onTimeLogs) {
			intakeLog.markReminderSent();
			Long ownerUserId = intakeLog.getProfile().getOwnerUser().getId();
			WebPushPayload payload = new WebPushPayload(
					"복약 시간 알림",
					String.format("%s님의 [%s] 복용 시간입니다.",
							intakeLog.getProfile().getName(),
							intakeLog.getMedication().getDisplayName()),
					"/profiles/" + intakeLog.getProfile().getId() + "/intake-logs",
					"intake-reminder-" + intakeLog.getId(),
					Map.of(
							"type", "INTAKE_REMINDER",
							"profileId", intakeLog.getProfile().getId(),
							"intakeLogId", intakeLog.getId()
					)
			);
			webPushNotificationService.sendToUserAsync(ownerUserId, payload);
			sentCount++;
		}

		List<IntakeLog> snoozeLogs = intakeLogRepository.findSnoozedDueForReminder(now);
		for (IntakeLog intakeLog : snoozeLogs) {
			intakeLog.markSnoozeReminderSent();
			Long ownerUserId = intakeLog.getProfile().getOwnerUser().getId();
			WebPushPayload payload = new WebPushPayload(
					"다시 알림 - 복약 시간",
					String.format("%s님의 [%s] 복용 확인을 잊지 마세요.",
							intakeLog.getProfile().getName(),
							intakeLog.getMedication().getDisplayName()),
					"/profiles/" + intakeLog.getProfile().getId() + "/intake-logs",
					"intake-snooze-" + intakeLog.getId() + "-" + intakeLog.getSnoozeCount(),
					Map.of(
							"type", "INTAKE_SNOOZE_REMINDER",
							"profileId", intakeLog.getProfile().getId(),
							"intakeLogId", intakeLog.getId(),
							"snoozeCount", intakeLog.getSnoozeCount()
					)
			);
			webPushNotificationService.sendToUserAsync(ownerUserId, payload);
			sentCount++;
		}

		return sentCount;
	}

	/**
	 * 유예 시간(missedThresholdMinutes)이 경과한 PENDING/SNOOZED 로그를 MISSED로 전환하고
	 * 수신 동의된 보호자(ProfileShare.receiveMissedAlert=true)에게 케어 알림을 발송한다.
	 */
	@Transactional
	public int processMissedIntakeLogs(OffsetDateTime now) {
		List<IntakeLog> candidates = intakeLogRepository.findAllByStatusInAndScheduledDateTimeBefore(
				List.of(IntakeStatus.PENDING, IntakeStatus.SNOOZED),
				now
		);
		if (candidates.isEmpty()) {
			return 0;
		}

		Map<Long, List<Long>> caregiverCache = new HashMap<>();
		int missedCount = 0;

		for (IntakeLog intakeLog : candidates) {
			Profile profile = intakeLog.getProfile();
			int thresholdMinutes = Math.max(0, profile.getMissedThresholdMinutes());
			OffsetDateTime deadline = intakeLog.getScheduledDateTime().plusMinutes(thresholdMinutes);

			if (!now.isAfter(deadline)) {
				continue;
			}

			intakeLog.markMissed();
			missedCount++;

			List<Long> caregiverUserIds = caregiverCache.computeIfAbsent(
					profile.getId(),
					this::findAlertTargetUserIds
			);
			if (caregiverUserIds.isEmpty()) {
				continue;
			}

			WebPushPayload payload = new WebPushPayload(
					"미복용 케어 알림",
					String.format("%s님이 [%s] 복용을 아직 완료하지 않았습니다.",
							profile.getName(),
							intakeLog.getMedication().getDisplayName()),
					"/profiles/" + profile.getId() + "/intake-logs",
					"intake-missed-" + intakeLog.getId(),
					Map.of(
							"type", "CAREGIVER_MISSED_ALERT",
							"profileId", profile.getId(),
							"intakeLogId", intakeLog.getId()
					)
			);
			webPushNotificationService.sendToUsersAsync(caregiverUserIds, payload);
		}

		if (missedCount > 0) {
			log.info("유예 시간 경과 복약 기록 {}건을 MISSED로 전환했습니다.", missedCount);
		}
		return missedCount;
	}

	private List<Long> findAlertTargetUserIds(Long profileId) {
		return profileShareRepository.findAcceptedAlertTargetsByProfileId(profileId).stream()
				.map(ProfileShare::getSharedUser)
				.filter(user -> user != null && user.getId() != null)
				.map(user -> user.getId())
				.distinct()
				.toList();
	}

	private ZoneId resolveZoneId(Profile profile) {
		if (profile != null
				&& profile.getOwnerUser() != null
				&& profile.getOwnerUser().getTimezone() != null
				&& !profile.getOwnerUser().getTimezone().isBlank()) {
			try {
				return ZoneId.of(profile.getOwnerUser().getTimezone().trim());
			} catch (DateTimeException ignored) {
				return DEFAULT_ZONE_ID;
			}
		}
		return DEFAULT_ZONE_ID;
	}
}
