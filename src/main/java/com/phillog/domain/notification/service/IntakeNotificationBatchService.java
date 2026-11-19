package com.phillog.domain.notification.service;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.intake.repository.IntakeLogRepository.ScheduleDateKey;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.event.WebPushDispatchEvent;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.schedule.service.ScheduleTimeCalculator;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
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
	private static final Comparator<IntakeLog> LOG_ID_ASC =
			Comparator.comparing(IntakeLog::getId, Comparator.nullsLast(Comparator.naturalOrder()));

	private final IntakeScheduleRepository intakeScheduleRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final ProfileShareRepository profileShareRepository;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 활성화된 모든 스케줄을 기준으로 당일 유효한 IntakeLog(PENDING)를 일괄 선생성한다.
	 * 대상 일자 집합의 기존 (scheduleId, scheduledDate) 키를 단일 SELECT로 일괄 조회해 N+1 쿼리를 차단한다.
	 */
	@Transactional
	public int materializeDailyIntakeLogs(OffsetDateTime now) {
		List<IntakeSchedule> activeSchedules = intakeScheduleRepository.findAllActiveWithProfileAndMedication();
		if (activeSchedules.isEmpty()) {
			return 0;
		}

		List<ScheduleMaterializationCandidate> candidates = new ArrayList<>();
		Set<LocalDate> targetDates = new LinkedHashSet<>();
		for (IntakeSchedule schedule : activeSchedules) {
			Profile profile = schedule.getProfile();
			ZoneId zoneId = resolveZoneId(profile);
			LocalDate targetDate = now.atZoneSameInstant(zoneId).toLocalDate();

			if (!scheduleTimeCalculator.isScheduledOnDate(schedule, targetDate)) {
				continue;
			}
			candidates.add(new ScheduleMaterializationCandidate(schedule, profile, zoneId, targetDate));
			targetDates.add(targetDate);
		}

		if (candidates.isEmpty()) {
			return 0;
		}

		Set<ScheduleDateKey> existingKeys = new HashSet<>(
				intakeLogRepository.findExistingScheduleDateKeysByScheduledDateIn(targetDates)
		);

		List<IntakeLog> newLogs = new ArrayList<>();
		for (ScheduleMaterializationCandidate candidate : candidates) {
			ScheduleDateKey key = new ScheduleDateKey(candidate.schedule().getId(), candidate.targetDate());
			if (existingKeys.contains(key)) {
				continue;
			}

			OffsetDateTime scheduledDateTime = ZonedDateTime
					.of(candidate.targetDate(), candidate.schedule().getPlannedTime(), candidate.zoneId())
					.toOffsetDateTime();

			newLogs.add(IntakeLog.builder()
					.schedule(candidate.schedule())
					.profile(candidate.profile())
					.medication(candidate.schedule().getMedication())
					.scheduledDate(candidate.targetDate())
					.scheduledDateTime(scheduledDateTime)
					.status(IntakeStatus.PENDING)
					.build());
			existingKeys.add(key);
		}

		if (!newLogs.isEmpty()) {
			intakeLogRepository.saveAll(newLogs);
			log.info("일일 복약 기록 {}건을 선생성했습니다.", newLogs.size());
		}
		return newLogs.size();
	}

	/**
	 * 정시 복약 알림(PENDING) 및 다시 알림(SNOOZED) 도래 대상을 프로필·그룹 단위로 묶어 Web Push를 비동기 발송한다.
	 */
	@Transactional
	public int processDueReminders(OffsetDateTime now) {
		int sentCount = 0;

		List<IntakeLog> onTimeLogs = intakeLogRepository.findPendingDueForReminder(
				now.minusMinutes(ON_TIME_LOOKBACK_MINUTES),
				now
		);
		for (GroupedNotification group : partitionLogsByGroup(onTimeLogs, true)) {
			group.logs().forEach(IntakeLog::markReminderSent);
			Long ownerUserId = group.profile().getOwnerUser().getId();
			String body = String.format("%s님의 %s 복용 시간입니다.",
					group.profile().getName(),
					buildMedicationLabel(group));
			WebPushPayload payload = buildNotificationPayload(
					"INTAKE_REMINDER",
					"복약 시간 알림",
					body,
					"intake-reminder",
					group,
					null
			);
			applicationEventPublisher.publishEvent(WebPushDispatchEvent.forUser(ownerUserId, payload, now));
			sentCount++;
		}

		List<IntakeLog> snoozeLogs = intakeLogRepository.findSnoozedDueForReminder(now);
		for (GroupedNotification group : partitionLogsByGroup(snoozeLogs, false)) {
			group.logs().forEach(IntakeLog::markSnoozeReminderSent);
			Long ownerUserId = group.profile().getOwnerUser().getId();
			int maxSnoozeCount = group.logs().stream()
					.mapToInt(IntakeLog::getSnoozeCount)
					.max()
					.orElse(0);
			String body = String.format("%s님의 %s 복용 확인을 잊지 마세요.",
					group.profile().getName(),
					buildMedicationLabel(group));
			WebPushPayload payload = buildNotificationPayload(
					"INTAKE_SNOOZE_REMINDER",
					"다시 알림 - 복약 시간",
					body,
					"intake-snooze",
					group,
					maxSnoozeCount
			);
			applicationEventPublisher.publishEvent(WebPushDispatchEvent.forUser(ownerUserId, payload, now));
			sentCount++;
		}

		return sentCount;
	}

	/**
	 * 유예 시간(missedThresholdMinutes)이 경과한 PENDING/SNOOZED 로그를 MISSED로 전환하고
	 * 수신 동의된 보호자(ProfileShare.receiveMissedAlert=true)에게 동시간대·그룹 단위 케어 알림을 발송한다.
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

		List<IntakeLog> expiredLogs = new ArrayList<>();
		for (IntakeLog intakeLog : candidates) {
			Profile profile = intakeLog.getProfile();
			int thresholdMinutes = Math.max(0, profile.getMissedThresholdMinutes());
			OffsetDateTime deadline = intakeLog.getScheduledDateTime().plusMinutes(thresholdMinutes);

			if (!now.isAfter(deadline)) {
				continue;
			}

			intakeLog.markMissed();
			expiredLogs.add(intakeLog);
		}

		if (expiredLogs.isEmpty()) {
			return 0;
		}

		// MISSED 후보 조회 쿼리에 ORDER BY가 없으므로 그룹 내/그룹 간 대표 선정 순서를 결정적으로 고정한다.
		expiredLogs.sort(
				Comparator.comparing((IntakeLog l) -> l.getScheduledDateTime().toInstant())
						.thenComparing(LOG_ID_ASC)
		);

		Map<Long, List<Long>> caregiverCache = new HashMap<>();
		for (GroupedNotification group : partitionLogsByGroup(expiredLogs, true)) {
			Profile profile = group.profile();
			List<Long> caregiverUserIds = caregiverCache.computeIfAbsent(
					profile.getId(),
					this::findAlertTargetUserIds
			);
			if (caregiverUserIds.isEmpty()) {
				continue;
			}

			String body = String.format("%s님이 %s 복용을 아직 완료하지 않았습니다.",
					profile.getName(),
					buildMedicationLabel(group));
			WebPushPayload payload = buildNotificationPayload(
					"CAREGIVER_MISSED_ALERT",
					"미복용 케어 알림",
					body,
					"intake-missed",
					group,
					null
			);
			applicationEventPublisher.publishEvent(WebPushDispatchEvent.forUsers(caregiverUserIds, payload, now));
		}

		int missedCount = expiredLogs.size();
		log.info("유예 시간 경과 복약 기록 {}건을 MISSED로 전환했습니다.", missedCount);
		return missedCount;
	}

	private List<GroupedNotification> partitionLogsByGroup(List<IntakeLog> logs, boolean groupByScheduledTime) {
		if (logs == null || logs.isEmpty()) {
			return List.of();
		}

		Map<BundleKey, List<IntakeLog>> buckets = new LinkedHashMap<>();
		int singletonSeq = 0;

		for (IntakeLog intakeLog : logs) {
			String groupName = normalizeGroupName(intakeLog.getMedication().getGroupName());
			BundleKey key;
			if (groupName == null) {
				// 미분류 약물(groupName == null)은 임의로 묶지 않고 개별 단건 발송을 유지한다.
				key = new BundleKey(intakeLog.getProfile().getId(), null, null, singletonSeq++);
			} else {
				Instant scheduledInstant = groupByScheduledTime
						? intakeLog.getScheduledDateTime().toInstant()
						: null;
				key = new BundleKey(intakeLog.getProfile().getId(), scheduledInstant, groupName, null);
			}
			buckets.computeIfAbsent(key, ignored -> new ArrayList<>()).add(intakeLog);
		}

		List<GroupedNotification> result = new ArrayList<>(buckets.size());
		for (Map.Entry<BundleKey, List<IntakeLog>> entry : buckets.entrySet()) {
			List<IntakeLog> groupLogs = entry.getValue();
			groupLogs.sort(LOG_ID_ASC);
			IntakeLog representative = groupLogs.getFirst();
			result.add(new GroupedNotification(
					representative.getProfile(),
					entry.getKey().groupName(),
					Collections.unmodifiableList(groupLogs)
			));
		}
		return result;
	}

	private WebPushPayload buildNotificationPayload(
			String type,
			String title,
			String body,
			String tagPrefix,
			GroupedNotification group,
			Integer snoozeCount
	) {
		Long representativeId = group.representative().getId();
		String tagBase = group.isBundled()
				? tagPrefix + "-group-" + representativeId
				: tagPrefix + "-" + representativeId;
		String tag = snoozeCount != null ? tagBase + "-" + snoozeCount : tagBase;
		String url = "/profiles/" + group.profile().getId() + "/intake-logs";
		Map<String, Object> data = buildPayloadData(type, group, snoozeCount);
		return new WebPushPayload(title, body, url, tag, data);
	}

	private String buildMedicationLabel(GroupedNotification group) {
		String representativeName = group.representative().getMedication().getDisplayName();
		String groupName = group.groupName();
		if (groupName == null) {
			return "[" + representativeName + "]";
		}
		if (group.logs().size() == 1) {
			return "[" + groupName + " \u00b7 " + representativeName + "]";
		}
		return "[" + groupName + " \u00b7 " + representativeName + " 외 " + (group.logs().size() - 1) + "건]";
	}

	private Map<String, Object> buildPayloadData(
			String type,
			GroupedNotification group,
			Integer snoozeCount
	) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("type", type);
		data.put("profileId", group.profile().getId());
		data.put("intakeLogId", group.representative().getId());
		data.put("intakeLogIds", group.logIds());
		data.put("count", group.logs().size());
		data.put("groupName", group.groupName());
		if (snoozeCount != null) {
			data.put("snoozeCount", snoozeCount);
		}
		return Collections.unmodifiableMap(data);
	}

	private String normalizeGroupName(String groupName) {
		if (groupName == null || groupName.isBlank()) {
			return null;
		}
		return groupName.trim();
	}

	private record ScheduleMaterializationCandidate(
			IntakeSchedule schedule,
			Profile profile,
			ZoneId zoneId,
			LocalDate targetDate
	) {
	}

	private record BundleKey(
			Long profileId,
			Instant scheduledInstant,
			String groupName,
			Integer singletonSeq
	) {
	}

	private record GroupedNotification(
			Profile profile,
			String groupName,
			List<IntakeLog> logs
	) {
		private IntakeLog representative() {
			return logs.getFirst();
		}

		private boolean isBundled() {
			return groupName != null && logs.size() >= 2;
		}

		private List<Long> logIds() {
			return logs.stream().map(IntakeLog::getId).toList();
		}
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
