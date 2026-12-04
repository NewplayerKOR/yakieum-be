package com.yakieum.domain.intake.service;

import com.yakieum.domain.intake.dto.DailyIntakeChecklistResponse;
import com.yakieum.domain.intake.dto.IntakeBatchStatusItemResponse;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateResponse;
import com.yakieum.domain.intake.dto.IntakeSnoozeRequest;
import com.yakieum.domain.intake.dto.IntakeSnoozeResponse;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.event.AwaitWebPushDispatch;
import com.yakieum.domain.notification.event.SchedulerDueCacheInvalidationEvent;
import com.yakieum.domain.notification.event.WebPushDispatchEvent;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.hibernate.proxy.HibernateProxy;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 일자별 복약 체크리스트(IntakeLog) On-Demand 보정 조회, 단건·다건(batch-status) 상태 전이(TAKEN/SKIPPED/PENDING 롤백),
 * 약물 잔여 수량 차감·복원, 가족 대리 복약 완료 실시간 알림(CAREGIVER_TAKEN_ALERT) 및 다시 알림(Snooze) 관리 서비스 (SRS.md 5.2~5.5·5.10절, API_SPEC.md 9.1~9.3·10.4절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeLogService {

	public static final int MAX_SNOOZE_COUNT = 3;
	private static final Set<Integer> ALLOWED_SNOOZE_MINUTES = Set.of(10, 30);
	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final Comparator<IntakeLog> LOG_ID_ASC =
			Comparator.comparing(IntakeLog::getId, Comparator.nullsLast(Comparator.naturalOrder()));

	private final IntakeLogRepository intakeLogRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final MedicationRepository medicationRepository;
	private final UserRepository userRepository;
	private final ProfileShareRepository profileShareRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 특정 일자(date)의 프로필 복약 체크리스트를 조회한다 (GET /api/v1/profiles/{profileId}/intake-logs?date=YYYY-MM-DD).
	 * 요청 일자가 당일(또는 미래)인 경우 활성 스케줄 중 누락된 IntakeLog를 On-Demand 보정 생성한 뒤 JOIN FETCH로 조회한다.
	 */
	@Transactional
	public DailyIntakeChecklistResponse getDailyChecklist(
			Long userId,
			Long profileId,
			LocalDate date
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		ZoneId zoneId = resolveZoneId(profile);
		LocalDate today = LocalDate.now(zoneId);
		LocalDate targetDate = date != null ? date : today;

		if (!targetDate.isBefore(today)) {
			materializeLogsForDateIfNeeded(profile, targetDate, zoneId);
		}

		List<IntakeLog> logs = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(profileId, targetDate);

		return DailyIntakeChecklistResponse.of(profile, targetDate, logs);
	}

	/**
	 * 복약 상태를 체크(TAKEN, SKIPPED)하거나 체크 취소(PENDING 롤백)하고 잔여 수량을 차감·복원한다 (PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status).
	 * 동시 요청 중복 전이와 잔여 수량 Lost Update를 방지하기 위해 IntakeLog → Medication 순으로 비관적 잠금(PESSIMISTIC_WRITE)을 획득한다.
	 * TAKEN으로 신규 전이된 경우 체크 본인을 제외한 수신 동의 보호자·소유자에게 CAREGIVER_TAKEN_ALERT를 비동기 발송한다.
	 */
	@AwaitWebPushDispatch
	@Transactional
	public IntakeStatusUpdateResponse updateIntakeStatus(
			Long userId,
			Long profileId,
			Long logId,
			IntakeStatusUpdateRequest request
	) {
		ProfileAccessContext accessContext = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		User checker = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		IntakeLog log = findIntakeLogForUpdateOrThrow(logId, profileId);
		IntakeStatus previousStatus = log.getStatus();
		IntakeStatus targetStatus = request.status();

		if (targetStatus == null
				|| previousStatus == targetStatus
				|| targetStatus == IntakeStatus.SNOOZED
				|| targetStatus == IntakeStatus.MISSED) {
			throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		Medication medication = lockMedicationIfQuantityChanges(log, previousStatus, targetStatus);
		String normalizedNote = normalizeNote(request.note());
		applyStatusTransition(
				log,
				medication,
				previousStatus,
				targetStatus,
				checker,
				request.actualTakenAt(),
				normalizedNote
		);

		if (targetStatus == IntakeStatus.TAKEN) {
			Profile effectiveProfile = accessContext != null && accessContext.profile() != null
					? accessContext.profile()
					: log.getProfile();
			dispatchCaregiverTakenAlert(effectiveProfile, checker, List.of(log));
		}
		publishDueCacheInvalidation("intake-status-update");

		return IntakeStatusUpdateResponse.of(log, previousStatus);
	}

	/**
	 * 1~30건의 복약 상태를 단일 트랜잭션으로 일괄 변경한다 (PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status).
	 * 데드락과 Lost Update를 방지하기 위해 IntakeLog를 id 오름차순으로 먼저 잠근 뒤,
	 * 수량 변동 대상 Medication을 id 오름차순으로 일괄 비관적 잠금(PESSIMISTIC_WRITE)한다.
	 * 미존재/타 프로필 logId 포함 시 404로 전체 롤백하며, 이미 목표 상태와 동일한 항목은 멱등 건너뜀(alreadyUpdated=true) 처리한다.
	 */
	@AwaitWebPushDispatch
	@Transactional
	public IntakeBatchStatusUpdateResponse batchUpdateIntakeStatus(
			Long userId,
			Long profileId,
			IntakeBatchStatusUpdateRequest request
	) {
		ProfileAccessContext accessContext = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		User checker = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		if (request == null || request.logIds() == null || request.logIds().isEmpty()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT);
		}

		IntakeStatus targetStatus = request.status();
		if (targetStatus == null
				|| targetStatus == IntakeStatus.SNOOZED
				|| targetStatus == IntakeStatus.MISSED) {
			throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		List<Long> uniqueLogIds = new ArrayList<>(new LinkedHashSet<>(request.logIds()));
		List<Long> sortedLogIds = uniqueLogIds.stream().sorted().toList();
		List<IntakeLog> fetchedLogs = intakeLogRepository
				.findAllByIdInAndProfileIdOrderByIdAscForUpdate(sortedLogIds, profileId);
		Map<Long, IntakeLog> logMap = fetchedLogs.stream()
				.collect(Collectors.toMap(IntakeLog::getId, Function.identity(), (a, b) -> a));

		if (logMap.size() != uniqueLogIds.size()) {
			throw new BusinessException(ErrorCode.INTAKE_LOG_NOT_FOUND);
		}

		List<Long> medicationIdsToLock = fetchedLogs.stream()
				.filter(log -> log.getStatus() != targetStatus && willMutateQuantity(log.getStatus(), targetStatus))
				.map(this::extractMedicationId)
				.filter(Objects::nonNull)
				.distinct()
				.sorted()
				.toList();
		Map<Long, Medication> lockedMedications = medicationIdsToLock.isEmpty()
				? Map.of()
				: medicationRepository.findAllByIdInOrderByIdAscForUpdate(medicationIdsToLock).stream()
						.collect(Collectors.toMap(Medication::getId, Function.identity(), (a, b) -> a));

		String normalizedNote = normalizeNote(request.note());
		List<IntakeBatchStatusItemResponse> items = new ArrayList<>(uniqueLogIds.size());
		List<IntakeLog> newlyTakenLogs = new ArrayList<>();
		int updatedCount = 0;
		int skippedCount = 0;

		for (Long logId : uniqueLogIds) {
			IntakeLog log = logMap.get(logId);
			IntakeStatus previousStatus = log.getStatus();

			if (previousStatus == targetStatus) {
				skippedCount++;
				items.add(IntakeBatchStatusItemResponse.of(log, previousStatus, true));
				continue;
			}

			Medication medication = resolveMedicationForTransition(log, lockedMedications);
			applyStatusTransition(
					log,
					medication,
					previousStatus,
					targetStatus,
					checker,
					request.actualTakenAt(),
					normalizedNote
			);
			updatedCount++;
			items.add(IntakeBatchStatusItemResponse.of(log, previousStatus, false));

			if (targetStatus == IntakeStatus.TAKEN) {
				newlyTakenLogs.add(log);
			}
		}

		if (!newlyTakenLogs.isEmpty()) {
			Profile effectiveProfile = accessContext != null && accessContext.profile() != null
					? accessContext.profile()
					: newlyTakenLogs.getFirst().getProfile();
			dispatchCaregiverTakenAlert(effectiveProfile, checker, newlyTakenLogs);
		}
		if (updatedCount > 0) {
			publishDueCacheInvalidation("intake-batch-status-update");
		}

		return new IntakeBatchStatusUpdateResponse(
				targetStatus,
				updatedCount,
				skippedCount,
				items
		);
	}

	/**
	 * 복약 기록에 대해 다시 알림(Snooze: 10분/30분, 최대 3회 제한)을 설정한다 (POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze).
	 */
	@Transactional
	public IntakeSnoozeResponse snoozeIntakeLog(
			Long userId,
			Long profileId,
			Long logId,
			IntakeSnoozeRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();

		if (request.snoozeMinutes() == null || !ALLOWED_SNOOZE_MINUTES.contains(request.snoozeMinutes())) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"다시 알림 시간은 10분 또는 30분만 선택할 수 있습니다."
			);
		}

		IntakeLog log = findIntakeLogForUpdateOrThrow(logId, profileId);
		if (log.getStatus() != IntakeStatus.PENDING && log.getStatus() != IntakeStatus.SNOOZED) {
			throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		if (log.getSnoozeCount() >= MAX_SNOOZE_COUNT) {
			throw new BusinessException(ErrorCode.INTAKE_SNOOZE_LIMIT_EXCEEDED);
		}

		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime nextSnoozeAt = OffsetDateTime.now(zoneId).plusMinutes(request.snoozeMinutes());
		log.snooze(nextSnoozeAt);
		publishDueCacheInvalidation("intake-snooze");

		return IntakeSnoozeResponse.of(log, MAX_SNOOZE_COUNT);
	}

	/**
	 * 지정된 일자(targetDate)에 유효한 활성 스케줄 중 아직 생성되지 않은 IntakeLog를 On-Demand 보정 생성한다.
	 */
	public void materializeLogsForDateIfNeeded(Profile profile, LocalDate targetDate, ZoneId zoneId) {
		List<IntakeSchedule> activeSchedules = intakeScheduleRepository
				.findAllWithMedicationByProfileIdAndActive(profile.getId(), true);

		boolean createdAny = false;
		for (IntakeSchedule schedule : activeSchedules) {
			if (!scheduleTimeCalculator.isScheduledOnDate(schedule, targetDate)) {
				continue;
			}
			if (intakeLogRepository.existsByScheduleIdAndScheduledDate(schedule.getId(), targetDate)) {
				continue;
			}

			OffsetDateTime scheduledDateTime = ZonedDateTime
					.of(targetDate, schedule.getPlannedTime(), zoneId)
					.toOffsetDateTime();

			IntakeLog log = IntakeLog.builder()
					.schedule(schedule)
					.profile(profile)
					.medication(schedule.getMedication())
					.scheduledDate(targetDate)
					.scheduledDateTime(scheduledDateTime)
					.status(IntakeStatus.PENDING)
					.build();

			intakeLogRepository.save(log);
			createdAny = true;
		}
		if (createdAny) {
			publishDueCacheInvalidation("intake-ondemand-materialize");
		}
	}

	private void applyStatusTransition(
			IntakeLog log,
			Medication medication,
			IntakeStatus previousStatus,
			IntakeStatus targetStatus,
			User checker,
			OffsetDateTime actualTakenAt,
			String normalizedNote
	) {
		switch (targetStatus) {
			case TAKEN -> {
				medication.deductQuantity();
				log.markTaken(checker, actualTakenAt, normalizedNote);
			}
			case SKIPPED -> {
				if (previousStatus == IntakeStatus.TAKEN) {
					medication.restoreQuantity();
				}
				log.markSkipped(checker, normalizedNote);
			}
			case PENDING -> {
				if (previousStatus == IntakeStatus.TAKEN) {
					medication.restoreQuantity();
				}
				log.resetToPending();
			}
			default -> throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}
	}

	private boolean willMutateQuantity(IntakeStatus previousStatus, IntakeStatus targetStatus) {
		return targetStatus == IntakeStatus.TAKEN || previousStatus == IntakeStatus.TAKEN;
	}

	private Medication lockMedicationIfQuantityChanges(
			IntakeLog log,
			IntakeStatus previousStatus,
			IntakeStatus targetStatus
	) {
		if (!willMutateQuantity(previousStatus, targetStatus)) {
			return log.getMedication();
		}
		Long medicationId = extractMedicationId(log);
		if (medicationId == null) {
			return log.getMedication();
		}
		return medicationRepository.findByIdForUpdate(medicationId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));
	}

	private Medication resolveMedicationForTransition(IntakeLog log, Map<Long, Medication> lockedMedications) {
		Long medicationId = extractMedicationId(log);
		if (medicationId != null && lockedMedications.containsKey(medicationId)) {
			return lockedMedications.get(medicationId);
		}
		return log.getMedication();
	}

	private Long extractMedicationId(IntakeLog log) {
		Medication medication = log.getMedication();
		if (medication == null) {
			return null;
		}
		if (medication instanceof HibernateProxy proxy) {
			Object identifier = proxy.getHibernateLazyInitializer().getIdentifier();
			return identifier instanceof Long id ? id : null;
		}
		return medication.getId();
	}

	private void dispatchCaregiverTakenAlert(
			Profile profile,
			User checker,
			List<IntakeLog> newlyTakenLogs
	) {
		if (profile == null || checker == null || newlyTakenLogs == null || newlyTakenLogs.isEmpty()) {
			return;
		}

		Set<Long> targetUserIds = new LinkedHashSet<>();
		if (profile.getOwnerUser() != null && profile.getOwnerUser().getId() != null) {
			targetUserIds.add(profile.getOwnerUser().getId());
		}

		if (profile.getId() != null) {
			List<ProfileShare> acceptedAlertShares = profileShareRepository
					.findAcceptedAlertTargetsByProfileId(profile.getId());
			if (acceptedAlertShares != null) {
				for (ProfileShare share : acceptedAlertShares) {
					if (share != null && share.getSharedUser() != null && share.getSharedUser().getId() != null) {
						targetUserIds.add(share.getSharedUser().getId());
					}
				}
			}
		}

		if (checker.getId() != null) {
			targetUserIds.remove(checker.getId());
		}
		if (targetUserIds.isEmpty()) {
			return;
		}

		List<IntakeLog> sortedLogs = new ArrayList<>(newlyTakenLogs);
		sortedLogs.sort(LOG_ID_ASC);
		IntakeLog representative = sortedLogs.getFirst();
		int count = sortedLogs.size();
		String commonGroupName = resolveCommonGroupName(sortedLogs);
		String representativeDisplayName = representative.getMedication().getDisplayName();

		String medicationLabel;
		String tag;
		if (count == 1) {
			medicationLabel = commonGroupName != null
					? "[" + commonGroupName + " \u00b7 " + representativeDisplayName + "]"
					: "[" + representativeDisplayName + "]";
			tag = "intake-taken-" + representative.getId();
		} else {
			medicationLabel = "[" + representativeDisplayName + " 외 " + (count - 1) + "건]";
			tag = "intake-taken-group-" + representative.getId();
		}

		boolean allNonOral = !sortedLogs.isEmpty() && sortedLogs.stream()
				.allMatch(logItem -> logItem.getMedication() != null
						&& AdministrationRoute.isNonOral(logItem.getMedication().getAdministrationRoute()));
		String actionNoun = allNonOral ? "사용" : "복약";

		String body = String.format(
				"%s님의 %s %s을 %s님이 완료 기록했습니다.",
				profile.getName(),
				medicationLabel,
				actionNoun,
				checker.getName()
		);
		String url = "/profiles/" + profile.getId() + "/intake-logs";

		Map<String, Object> data = new LinkedHashMap<>();
		data.put("type", "CAREGIVER_TAKEN_ALERT");
		data.put("profileId", profile.getId());
		data.put("intakeLogId", representative.getId());
		data.put("intakeLogIds", sortedLogs.stream().map(IntakeLog::getId).toList());
		data.put("count", count);
		data.put("groupName", commonGroupName);
		data.put("checkedByUserName", checker.getName());

		WebPushPayload payload = new WebPushPayload(
				"복약 완료 알림",
				body,
				url,
				tag,
				Collections.unmodifiableMap(data)
		);
		applicationEventPublisher.publishEvent(WebPushDispatchEvent.forUsers(targetUserIds, payload));
	}

	private String resolveCommonGroupName(List<IntakeLog> logs) {
		String candidate = null;
		for (int i = 0; i < logs.size(); i++) {
			String groupName = normalizeGroupName(logs.get(i).getMedication().getGroupName());
			if (groupName == null) {
				return null;
			}
			if (i == 0) {
				candidate = groupName;
			} else if (!candidate.equals(groupName)) {
				return null;
			}
		}
		return candidate;
	}

	private String normalizeGroupName(String groupName) {
		if (groupName == null || groupName.isBlank()) {
			return null;
		}
		return groupName.trim();
	}

	private String normalizeNote(String note) {
		return (note != null && !note.isBlank()) ? note.trim() : null;
	}

	private IntakeLog findIntakeLogForUpdateOrThrow(Long logId, Long profileId) {
		return intakeLogRepository.findByIdAndProfileIdForUpdate(logId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INTAKE_LOG_NOT_FOUND));
	}

	private void publishDueCacheInvalidation(String reason) {
		if (applicationEventPublisher != null) {
			applicationEventPublisher.publishEvent(SchedulerDueCacheInvalidationEvent.of(reason));
		}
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
