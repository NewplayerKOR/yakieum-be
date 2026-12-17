package com.yakieum.domain.notification.service;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.IntakeLogRepository.PendingMissedDeadlineProjection;
import com.yakieum.domain.intake.repository.IntakeLogRepository.ScheduleDateKey;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.event.AwaitWebPushDispatch;
import com.yakieum.domain.notification.event.SchedulerDueCacheInvalidationEvent;
import com.yakieum.domain.notification.event.WebPushDispatchEvent;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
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
 * 복약 알림 배치 전반을 처리하는 핵심 서비스이다.
 *
 * <p>자정 일일 {@link IntakeLog} 선생성, Smart Gate용 다음 도래 시각 산출,
 * 15분 룩백 정시 및 Snooze 만료 복약 알림 발송, 유예 시간 경과 미복용({@code MISSED}) 자동 전환과
 * 보호자 케어 알림, 소진 임박 저재고 알림({@code LOW_STOCK_ALERT})을 담당한다.
 * 알림을 발행하는 배치 메서드에는 {@link AwaitWebPushDispatch}를 적용해 트랜잭션 커넥션 반납 후
 * Cloud Run 응답 반환 전에 비동기 Web Push 완료를 대기하도록 보장한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntakeNotificationBatchService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// Cloud Run 콜드 스타트나 1분 tick 지연을 흡수하면서도 오래된 과거 알림 오발송을 막기 위한 정시 알림 룩백 구간(15분)이다.
	private static final int ON_TIME_LOOKBACK_MINUTES = 15;
	// 예상 소진 잔여 일수가 3일 이하일 때 저재고 경고 알림을 발송하는 기준 임계치이다.
	private static final int LOW_STOCK_DAYS_THRESHOLD = 3;
	// 묶음 알림의 대표 로그 ID와 페이로드 배열 순서를 항상 결정적으로 고정하기 위한 정렬 기준이다.
	private static final Comparator<IntakeLog> LOG_ID_ASC =
			Comparator.comparing(IntakeLog::getId, Comparator.nullsLast(Comparator.naturalOrder()));

	private final IntakeScheduleRepository intakeScheduleRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final MedicationRepository medicationRepository;
	private final ProfileShareRepository profileShareRepository;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final MedicationDepletionCalculator medicationDepletionCalculator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 활성화된 모든 스케줄을 기준으로 각 프로필 소유자의 타임존에 맞는 당일 {@link IntakeLog}({@code PENDING})를 일괄 선생성한다.
	 *
	 * <p>대상 일자 집합에 이미 존재하는 {@code (scheduleId, scheduledDate)} 복합 키를 단일 {@code SELECT}로
	 * 일괄 조회해 스케줄 수만큼의 N+1 존재 검사를 차단하며, 신규 로그가 저장되면 {@code AFTER_COMMIT}으로
	 * Smart Gate 캐시를 무효화한다.
	 *
	 * @param now 일일 선생성 기준 시각
	 * @return 신규 생성된 {@link IntakeLog} 건수
	 */
	@Transactional
	public int materializeDailyIntakeLogs(OffsetDateTime now) {
		List<IntakeSchedule> activeSchedules = intakeScheduleRepository.findAllActiveWithProfileAndMedication();
		if (activeSchedules.isEmpty()) {
			return 0;
		}

		// 1단계: 프로필 소유자 타임존 기준 오늘 날짜에 복용 예정인 활성 스케줄 후보와 대상 일자 집합을 수집한다.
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

		// 2단계: 대상 일자 집합의 기존 (scheduleId, scheduledDate) 복합 키를 단일 SELECT로 일괄 조회해 N+1을 차단한다.
		Set<ScheduleDateKey> existingKeys = new HashSet<>(
				intakeLogRepository.findExistingScheduleDateKeysByScheduledDateIn(targetDates)
		);

		// 3단계: 미생성 스케줄만 PENDING 로그로 일괄 저장하고 Smart Gate 캐시 무효화 이벤트를 발행한다.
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
			// 동일 배치 내 중복 스케줄 유입 시에도 중복 INSERT가 발생하지 않도록 메모리 키 집합을 즉시 갱신한다.
			existingKeys.add(key);
		}

		if (!newLogs.isEmpty()) {
			intakeLogRepository.saveAll(newLogs);
			applicationEventPublisher.publishEvent(
					SchedulerDueCacheInvalidationEvent.of("daily-materialize")
			);
			log.info("일일 복약 기록 {}건을 선생성했습니다.", newLogs.size());
		}
		return newLogs.size();
	}

	/**
	 * Smart Gate 캐싱용 다음 스케줄러 도래 시각을 산출한다 (SRS.md 5.18절).
	 *
	 * <p>1) 다음 정시 알림 예정 시각({@code PENDING}, {@code reminderSent=false}, {@code alarmEnabled=true}, {@code active=true}),
	 * 2) 다음 다시 알림 예정 시각({@code SNOOZED}, {@code snoozeReminderSent=false}),
	 * 3) 미완료({@code PENDING}/{@code SNOOZED}) 로그의 다음 미복용 마감 시각({@code scheduledDateTime + missedThresholdMinutes}),
	 * 4) 다음 자정({@code Asia/Seoul}) 상한 시각 중 가장 이른 시각을 반환한다.
	 *
	 * @param now 산출 기준 시각({@code null}이면 {@code Asia/Seoul} 현재 시각을 사용한다)
	 * @return Upstash Redis Smart Gate에 캐싱할 다음 도래 시각
	 */
	@Transactional(readOnly = true)
	public OffsetDateTime computeNextDueTime(OffsetDateTime now) {
		OffsetDateTime effectiveNow = now != null ? now : OffsetDateTime.now(DEFAULT_ZONE_ID);
		// 알림 예정이 전혀 없더라도 다음 날 자정 경계에서는 반드시 DB 점검이 재개되도록 KST 다음 자정을 상한으로 둔다.
		OffsetDateTime nextMidnightKst = effectiveNow.atZoneSameInstant(DEFAULT_ZONE_ID)
				.toLocalDate()
				.plusDays(1)
				.atStartOfDay(DEFAULT_ZONE_ID)
				.toOffsetDateTime();

		OffsetDateTime earliest = nextMidnightKst;

		OffsetDateTime nextOnTime = intakeLogRepository.findEarliestPendingReminderTime(
				effectiveNow.minusMinutes(ON_TIME_LOOKBACK_MINUTES)
		);
		earliest = earlierOf(earliest, nextOnTime);

		OffsetDateTime nextSnooze = intakeLogRepository.findEarliestSnoozeReminderTime();
		earliest = earlierOf(earliest, nextSnooze);

		// DB 방언별 날짜 가감 SQL 차이를 피하기 위해 경량 프로젝션만 읽어 Java에서 미복용 마감 시각을 계산한다.
		List<PendingMissedDeadlineProjection> missedCandidates = intakeLogRepository
				.findPendingMissedDeadlinesBefore(
						List.of(IntakeStatus.PENDING, IntakeStatus.SNOOZED),
						nextMidnightKst
				);
		if (missedCandidates != null) {
			for (PendingMissedDeadlineProjection candidate : missedCandidates) {
				if (candidate == null || candidate.scheduledDateTime() == null) {
					continue;
				}
				int thresholdMinutes = Math.max(0, candidate.missedThresholdMinutes());
				OffsetDateTime deadline = candidate.scheduledDateTime().plusMinutes(thresholdMinutes);
				earliest = earlierOf(earliest, deadline);
			}
		}

		return earliest;
	}

	private OffsetDateTime earlierOf(OffsetDateTime current, OffsetDateTime candidate) {
		if (candidate == null) {
			return current;
		}
		if (current == null || candidate.toInstant().isBefore(current.toInstant())) {
			return candidate;
		}
		return current;
	}

	/**
	 * 15분 룩백 구간 내 도래한 정시 복약 알림({@code PENDING})과 Snooze 만료 다시 알림({@code SNOOZED})을
	 * 프로필·그룹 단위로 묶어 발송 플래그를 갱신하고 {@link WebPushDispatchEvent}를 발행한다.
	 *
	 * <p>{@link AwaitWebPushDispatch}가 {@code @Transactional} 바깥에서 커넥션 반납 후 비동기 발송 완료를 대기한다.
	 *
	 * @param now 알림 도래 판정 기준 시각
	 * @return 발송 이벤트를 발행한 알림(그룹·단건) 수
	 */
	@AwaitWebPushDispatch
	@Transactional
	public int processDueReminders(OffsetDateTime now) {
		int sentCount = 0;

		// 1단계: 15분 룩백 구간 내 미발송 정시 복약 알림(PENDING)을 프로필·예정 시각·그룹 단위로 묶어 발행한다.
		List<IntakeLog> onTimeLogs = intakeLogRepository.findPendingDueForReminder(
				now.minusMinutes(ON_TIME_LOOKBACK_MINUTES),
				now
		);
		for (GroupedNotification group : partitionLogsByGroup(onTimeLogs, true)) {
			group.logs().forEach(IntakeLog::markReminderSent);
			Long ownerUserId = group.profile().getOwnerUser().getId();
			String actionVerb = resolveActionVerb(group);
			String body = String.format("%s님의 %s %s 시간입니다.",
					group.profile().getName(),
					buildMedicationLabel(group),
					actionVerb);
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

		// 2단계: Snooze 만료 시각이 도래한 다시 알림(SNOOZED)을 프로필·그룹 단위로 묶어 발행한다.
		List<IntakeLog> snoozeLogs = intakeLogRepository.findSnoozedDueForReminder(now);
		for (GroupedNotification group : partitionLogsByGroup(snoozeLogs, false)) {
			group.logs().forEach(IntakeLog::markSnoozeReminderSent);
			Long ownerUserId = group.profile().getOwnerUser().getId();
			int maxSnoozeCount = group.logs().stream()
					.mapToInt(IntakeLog::getSnoozeCount)
					.max()
					.orElse(0);
			String actionVerb = resolveActionVerb(group);
			String body = String.format("%s님의 %s %s 확인을 잊지 마세요.",
					group.profile().getName(),
					buildMedicationLabel(group),
					actionVerb);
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
	 * 프로필별 유예 시간({@code missedThresholdMinutes})이 경과한 {@code PENDING}/{@code SNOOZED} 로그를
	 * {@code MISSED}로 자동 전환하고, 수신 동의된 보호자({@code ProfileShare.receiveMissedAlert=true})에게
	 * 동시간대·그룹 단위 케어 알림({@code CAREGIVER_MISSED_ALERT})을 발행한다.
	 *
	 * @param now 미복용 판정 기준 시각
	 * @return {@code MISSED} 상태로 전환된 {@link IntakeLog} 건수
	 */
	@AwaitWebPushDispatch
	@Transactional
	public int processMissedIntakeLogs(OffsetDateTime now) {
		// 1단계: 예정 시각이 지난 미완료 로그 중 프로필별 유예 시간이 경과한 항목만 선별해 MISSED로 전환한다.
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

		// 2단계: 전환된 로그를 동시간대·그룹 단위로 묶고, 프로필별 보호자 목록을 로컬 캐싱해 중복 조회 없이 알림을 발행한다.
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

			String actionVerb = resolveActionVerb(group);
			String body = String.format("%s님이 %s %s을 아직 완료하지 않았습니다.",
					profile.getName(),
					buildMedicationLabel(group),
					actionVerb);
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

	/**
	 * 알림 대상 로그 목록을 프로필·약물 그룹(선택적으로 예정 시각 포함) 단위로 묶어 결정적 순서로 분할한다.
	 *
	 * <p>미분류 약물({@code groupName == null})은 고유 시퀀스 키를 부여해 개별 단건 알림을 유지하며,
	 * 그룹에 속한 약물은 {@code LOG_ID_ASC} 정렬 후 첫 번째 항목을 대표 로그로 선정한다.
	 */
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

	// 묶음 여부와 Snooze 차수를 반영한 브라우저 알림 중복 대체용 tag와 공통 페이로드를 조립한다.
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

	// 그룹 내 모든 약물이 점안·외용 등 비경구 제형일 때만 "사용"을 쓰고, 경구 약물이 하나라도 섞이면 "복용"을 사용한다.
	private String resolveActionVerb(GroupedNotification group) {
		boolean allNonOral = !group.logs().isEmpty() && group.logs().stream()
				.allMatch(logItem -> logItem.getMedication() != null
						&& AdministrationRoute.isNonOral(logItem.getMedication().getAdministrationRoute()));
		return allNonOral ? "사용" : "복용";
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

	/**
	 * 매일 09:00 KST 소진 임박({@code daysRemaining <= 3} 또는 잔여 수량 부족) 정기 약물을 탐지해
	 * 소유자 및 {@code ACCEPTED} 보호자에게 {@code LOW_STOCK_ALERT} 발송 이벤트를 발행한다 (SRS.md 5.12.3절).
	 *
	 * <p>약물별 {@code lastLowStockAlertDate}를 소유자 타임존 기준 당일과 비교해 동일 일자 중복 발송을 차단하며,
	 * 사용자별 {@code receiveLowStockAlert} 토글 필터링은 후속 {@link WebPushNotificationService}가 수행한다.
	 *
	 * @param now 저재고 판정 기준 시각
	 * @return 저재고 알림 발송 이벤트를 발행한 약물 건수
	 */
	@AwaitWebPushDispatch
	@Transactional
	public int processLowStockAlerts(OffsetDateTime now) {
		List<Medication> candidates = medicationRepository
				.findAllActiveRegularWithProfileAndOwnerAndRemainingQuantity();
		if (candidates.isEmpty()) {
			return 0;
		}

		// 1단계: 후보 약물의 활성 스케줄과 프로필별 ACCEPTED 보호자를 IN 절로 일괄 조회해 루프 내 N+1을 방지한다.
		List<Long> medicationIds = candidates.stream()
				.map(Medication::getId)
				.filter(id -> id != null)
				.toList();
		List<Long> profileIds = candidates.stream()
				.map(med -> med.getProfile().getId())
				.filter(id -> id != null)
				.distinct()
				.toList();

		Map<Long, List<IntakeSchedule>> activeSchedulesByMedId = new HashMap<>();
		for (IntakeSchedule schedule : intakeScheduleRepository.findByMedicationIdInAndActiveTrue(medicationIds)) {
			if (schedule != null && schedule.getMedication() != null && schedule.getMedication().getId() != null) {
				activeSchedulesByMedId
						.computeIfAbsent(schedule.getMedication().getId(), k -> new ArrayList<>())
						.add(schedule);
			}
		}

		Map<Long, List<ProfileShare>> acceptedSharesByProfileId = new HashMap<>();
		for (ProfileShare share : profileShareRepository.findAcceptedSharesWithUserByProfileIdIn(profileIds)) {
			if (share != null && share.getProfile() != null && share.getProfile().getId() != null) {
				acceptedSharesByProfileId
						.computeIfAbsent(share.getProfile().getId(), k -> new ArrayList<>())
						.add(share);
			}
		}

		// 2단계: 약물별 당일 중복 발송을 건너뛰고 예상 소진 잔여 일수(3일 이하) 또는 수량 기준으로 저재고를 판정한다.
		int alertCount = 0;
		for (Medication medication : candidates) {
			Profile profile = medication.getProfile();
			ZoneId zoneId = resolveZoneId(profile);
			LocalDate today = now.atZoneSameInstant(zoneId).toLocalDate();

			if (today.equals(medication.getLastLowStockAlertDate())) {
				continue;
			}

			List<IntakeSchedule> activeSchedules = activeSchedulesByMedId
					.getOrDefault(medication.getId(), List.of());
			DepletionEstimate estimate = medicationDepletionCalculator.estimate(medication, activeSchedules, today);
			boolean lowStockByQuantity = MedicationResponse.isLowStock(
					medication.getRemainingQuantity(),
					medication.getDosageAmount()
			);
			boolean lowStockByDays = estimate.daysRemaining() != null
					&& estimate.daysRemaining() <= LOW_STOCK_DAYS_THRESHOLD;

			if (!lowStockByDays && !lowStockByQuantity) {
				continue;
			}

			// 3단계: 소유자와 수락된 보호자 ID를 모아 당일 발송 일자를 마킹한 뒤 비동기 발송 이벤트를 발행한다.
			Set<Long> targetUserIds = new LinkedHashSet<>();
			if (profile.getOwnerUser() != null && profile.getOwnerUser().getId() != null) {
				targetUserIds.add(profile.getOwnerUser().getId());
			}
			for (ProfileShare share : acceptedSharesByProfileId.getOrDefault(profile.getId(), List.of())) {
				if (share.getSharedUser() != null && share.getSharedUser().getId() != null) {
					targetUserIds.add(share.getSharedUser().getId());
				}
			}

			medication.markLowStockAlertSent(today);
			if (targetUserIds.isEmpty()) {
				continue;
			}

			String body = buildLowStockAlertBody(profile, medication, estimate);
			String url = "/profiles/" + profile.getId() + "/medications/" + medication.getId();
			String tag = "low-stock-alert-" + medication.getId() + "-" + today;

			Map<String, Object> data = new LinkedHashMap<>();
			data.put("type", NotificationType.LOW_STOCK_ALERT.name());
			data.put("profileId", profile.getId());
			data.put("medicationId", medication.getId());
			data.put("remainingQuantity", medication.getRemainingQuantity());
			if (estimate.daysRemaining() != null) {
				data.put("daysRemaining", estimate.daysRemaining());
			}
			if (estimate.estimatedDepletionDate() != null) {
				data.put("estimatedDepletionDate", estimate.estimatedDepletionDate().toString());
			}

			WebPushPayload payload = new WebPushPayload(
					"약물 소진 임박 알림",
					body,
					url,
					tag,
					Collections.unmodifiableMap(data)
			);
			applicationEventPublisher.publishEvent(WebPushDispatchEvent.forUsers(targetUserIds, payload, now));
			alertCount++;
		}

		if (alertCount > 0) {
			log.info("소진 임박 알림(LOW_STOCK_ALERT) {}건을 발송 큐에 적재했습니다.", alertCount);
		}
		return alertCount;
	}

	private String buildLowStockAlertBody(
			Profile profile,
			Medication medication,
			DepletionEstimate estimate
	) {
		if (estimate.daysRemaining() != null) {
			return String.format(
					"%s님의 [%s] 잔여 수량이 약 %d일분 남았습니다. 재처방·리필을 준비해 주세요.",
					profile.getName(),
					medication.getDisplayName(),
					estimate.daysRemaining()
			);
		}
		return String.format(
				"%s님의 [%s] 잔여 수량이 부족합니다. 재처방·리필을 준비해 주세요.",
				profile.getName(),
				medication.getDisplayName()
		);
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

	// 프로필 소유자의 타임존이 비어 있거나 잘못된 식별자이면 기본 한국 표준시(Asia/Seoul)로 안전 폴백한다.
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
