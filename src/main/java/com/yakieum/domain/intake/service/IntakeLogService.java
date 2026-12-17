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
 * 일자별 정기 복약 체크리스트({@link IntakeLog})의 On-Demand 보정 조회, 단건·다건({@code batch-status}) 상태 전이
 * ({@code TAKEN}/{@code SKIPPED}/{@code PENDING} 롤백), 약물 잔여 수량 차감·복원, 가족 대리 복약 완료 실시간 알림
 * ({@code CAREGIVER_TAKEN_ALERT}) 및 다시 알림(Snooze)을 관리하는 서비스이다 (SRS.md 5.2~5.5·5.10절, API_SPEC.md 9.1~9.3·10.4절).
 *
 * <p>동시 복약 체크 요청에서 중복 상태 전이와 약물 잔여 수량({@code remainingQuantity}) Lost Update 및 AB-BA 데드락을
 * 차단하기 위해, {@code IntakeLog.id ASC -> Medication.id ASC} 순의 2단계 비관적 쓰기 잠금({@code PESSIMISTIC_WRITE})을 적용한다.
 *
 * <p>보호자 알림이 발행되는 상태 전이 메서드에는 {@link AwaitWebPushDispatch}를 부착해 {@code @Transactional} 커밋 및
 * DB 커넥션 반납 이후 바깥 경계에서 비동기 Web Push 발송 완료를 제한 시간 동안 대기한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeLogService {

	// 단건 복약 기록당 허용되는 최대 다시 알림(Snooze) 횟수와 허용 지연 분(10분·30분) 정책이다.
	public static final int MAX_SNOOZE_COUNT = 3;
	private static final Set<Integer> ALLOWED_SNOOZE_MINUTES = Set.of(10, 30);
	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// 다건 일괄 복약 완료 알림에서 대표 약물과 로그 ID 목록 순서를 결정론적으로 고정하기 위한 정렬 기준이다.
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
	 * 특정 일자({@code date}, 생략 시 프로필 소유자 타임존 기준 오늘)의 프로필 복약 체크리스트를 조회한다
	 * ({@code GET /api/v1/profiles/{profileId}/intake-logs?date=YYYY-MM-DD}).
	 *
	 * <p>{@code VIEWER} 이상 권한을 검증한다. 요청 일자가 당일 이후이면 자정 배치 누락·신규 스케줄 추가분을 보완하기 위해
	 * 활성 스케줄의 미생성 {@link IntakeLog}를 On-Demand로 보정 생성한 뒤 {@code JOIN FETCH}로 일괄 조회한다.
	 * 과거 일자는 기존 복약 이력을 임의로 변형하지 않도록 보정 생성을 수행하지 않는다.
	 *
	 * @param userId 조회를 요청하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param date 조회할 예정 일자({@code null}이면 프로필 소유자 타임존 기준 오늘 적용)
	 * @return 복약 항목 목록과 일일 진행 요약 응답 DTO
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

		// 과거 일자는 기존 이력 보존을 위해 건드리지 않고, 오늘 이후 일자만 누락 스케줄을 보정 생성한다.
		if (!targetDate.isBefore(today)) {
			materializeLogsForDateIfNeeded(profile, targetDate, zoneId);
		}

		List<IntakeLog> logs = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(profileId, targetDate);

		return DailyIntakeChecklistResponse.of(profile, targetDate, logs);
	}

	/**
	 * 단건 복약 상태를 체크({@code TAKEN}, {@code SKIPPED})하거나 체크 취소({@code PENDING} 롤백)하고
	 * 약물 잔여 수량을 차감·복원한다 ({@code PATCH /api/v1/profiles/{profileId}/intake-logs/{logId}/status}).
	 *
	 * <p>동시 요청의 중복 전이와 {@code remainingQuantity} Lost Update를 차단하기 위해
	 * {@code IntakeLog -> Medication} 순으로 2단계 비관적 쓰기 잠금({@code PESSIMISTIC_WRITE})을 획득한다.
	 * {@code TAKEN}으로 전이하면 1회 복용량만큼 차감하고, {@code TAKEN}에서 {@code SKIPPED}·{@code PENDING}으로
	 * 이탈하면 차감했던 수량을 복원한다. {@code TAKEN} 신규 전이 시 체크 본인을 제외한 소유자·수신 동의 보호자에게
	 * {@code CAREGIVER_TAKEN_ALERT}를 발행하며, {@link AwaitWebPushDispatch}가 트랜잭션 커밋 이후 발송 완료를 대기한다.
	 *
	 * @param userId 상태 변경을 수행하는 인증 회원 ID({@code EDITOR} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param logId 상태를 변경할 복약 기록 ID
	 * @param request 목표 상태, 실제 복용 시각, 메모를 담은 요청 DTO
	 * @return 변경 전·후 상태와 갱신된 잔여 수량을 담은 응답 DTO
	 * @throws BusinessException 동일 상태 재전이·시스템 상태({@code SNOOZED}/{@code MISSED}) 지정 또는 기록 미존재 시 예외를 발생시킨다.
	 */
	@AwaitWebPushDispatch
	@Transactional
	public IntakeStatusUpdateResponse updateIntakeStatus(
			Long userId,
			Long profileId,
			Long logId,
			IntakeStatusUpdateRequest request
	) {
		// 1. 편집 권한 및 체크 회원을 검증한 뒤 1단계로 IntakeLog 행에 PESSIMISTIC_WRITE 잠금을 획득한다.
		ProfileAccessContext accessContext = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		User checker = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		IntakeLog log = findIntakeLogForUpdateOrThrow(logId, profileId);
		IntakeStatus previousStatus = log.getStatus();
		IntakeStatus targetStatus = request.status();

		// 2. 동일 상태 재전이 및 시스템 전용 상태(SNOOZED, MISSED)로의 직접 전이를 차단한다.
		if (targetStatus == null
				|| previousStatus == targetStatus
				|| targetStatus == IntakeStatus.SNOOZED
				|| targetStatus == IntakeStatus.MISSED) {
			throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		// 3. 수량 변동이 발생하는 전이(TAKEN 진입·이탈)에만 2단계 Medication 잠금을 획득해 상태와 재고를 원자적으로 갱신한다.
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

		// 4. TAKEN 신규 전이 시 보호자 알림을 발행하고, 상태 변화에 맞춰 스케줄러 Smart Gate 캐시를 무효화한다.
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
	 * 1~30건의 복약 상태를 단일 트랜잭션으로 일괄 변경한다
	 * ({@code PATCH /api/v1/profiles/{profileId}/intake-logs/batch-status}).
	 *
	 * <p>교차 잠금(AB-BA 데드락)과 잔여 수량 Lost Update를 차단하기 위해 모든 트랜잭션이 동일한
	 * {@code IntakeLog.id ASC -> Medication.id ASC} 순서로 2단계 {@code PESSIMISTIC_WRITE} 잠금을 획득한다.
	 * 미존재하거나 타 프로필 소속인 {@code logId}가 1건이라도 포함되면 {@code 404(INTAKE_LOG_NOT_FOUND)}로 전체 롤백하며,
	 * 이미 목표 상태와 동일한 항목은 멱등 건너뜀({@code alreadyUpdated = true}) 처리하고 응답은 클라이언트 요청 순서를 보존한다.
	 * 신규 {@code TAKEN} 건들은 건별 발송 대신 단일 {@code CAREGIVER_TAKEN_ALERT}로 집계 발행한다.
	 *
	 * @param userId 일괄 상태 변경을 수행하는 인증 회원 ID({@code EDITOR} 이상 권한 필요)
	 * @param profileId 대상 프로필 ID
	 * @param request 복약 기록 ID 목록(1~30건), 목표 상태, 실제 복용 시각, 메모를 담은 요청 DTO
	 * @return 변경 건수, 멱등 건너뜀 건수, 요청 순서대로 정렬된 항목별 결과 응답 DTO
	 * @throws BusinessException 목록 누락, 허용 불가 목표 상태, 미존재·타 프로필 기록 포함 시 예외를 발생시킨다.
	 */
	@AwaitWebPushDispatch
	@Transactional
	public IntakeBatchStatusUpdateResponse batchUpdateIntakeStatus(
			Long userId,
			Long profileId,
			IntakeBatchStatusUpdateRequest request
	) {
		// 1. 편집 권한·체크 회원과 요청 목록·목표 상태 유효성을 검증한다.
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

		// 2. 클라이언트 요청 순서를 보존한 uniqueLogIds와 별개로 id ASC 정렬해 1단계 IntakeLog 잠금을 획득한다.
		List<Long> uniqueLogIds = new ArrayList<>(new LinkedHashSet<>(request.logIds()));
		List<Long> sortedLogIds = uniqueLogIds.stream().sorted().toList();
		List<IntakeLog> fetchedLogs = intakeLogRepository
				.findAllByIdInAndProfileIdOrderByIdAscForUpdate(sortedLogIds, profileId);
		Map<Long, IntakeLog> logMap = fetchedLogs.stream()
				.collect(Collectors.toMap(IntakeLog::getId, Function.identity(), (a, b) -> a));

		if (logMap.size() != uniqueLogIds.size()) {
			throw new BusinessException(ErrorCode.INTAKE_LOG_NOT_FOUND);
		}

		// 3. 실제 수량 변동이 발생하는 Medication ID만 프록시 미초기화 상태로 추출해 id ASC 순으로 2단계 잠금을 획득한다.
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

		// 4. 클라이언트 요청 순서를 유지하며 상태 전이와 수량 증감을 적용하고, 동일 상태 항목은 멱등 건너뜀 처리한다.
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

		// 5. 신규 TAKEN 건들을 단일 보호자 알림으로 집계 발행하고, 실제 변경 건이 있을 때만 Smart Gate 캐시를 무효화한다.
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
	 * 복약 기록에 대해 다시 알림(Snooze: 10분 또는 30분, 최대 3회 제한)을 설정한다
	 * ({@code POST /api/v1/profiles/{profileId}/intake-logs/{logId}/snooze}).
	 *
	 * <p>{@code EDITOR} 이상 권한을 검증하고 {@code IntakeLog} 행에 {@code PESSIMISTIC_WRITE} 잠금을 획득해
	 * 동시 Snooze 요청으로 최대 횟수({@link #MAX_SNOOZE_COUNT})가 초과되는 경합을 방지한다.
	 * {@code PENDING} 또는 {@code SNOOZED} 상태에서만 허용되며, 다음 재알림 시각이 스케줄러에 즉시 반영되도록
	 * {@link SchedulerDueCacheInvalidationEvent}를 발행한다.
	 *
	 * @param userId Snooze를 요청하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param logId 대상 복약 기록 ID
	 * @param request 지연 분({@code 10} 또는 {@code 30}) 요청 DTO
	 * @return 갱신된 Snooze 횟수, 잔여 횟수, 다음 재알림 시각 응답 DTO
	 * @throws BusinessException 허용 외 지연 분, 불가 상태, 최대 Snooze 횟수 초과 시 예외를 발생시킨다.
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
	 * 지정된 일자({@code targetDate})에 복용 주기가 일치하는 활성 스케줄 중 아직 생성되지 않은
	 * {@link IntakeLog}를 On-Demand로 보정 생성한다.
	 *
	 * <p>신규 로그가 1건 이상 생성되면 스케줄러 Smart Gate가 신규 정시 알림 시각을 놓치지 않도록
	 * {@link SchedulerDueCacheInvalidationEvent}를 발행한다.
	 *
	 * @param profile 대상 프로필 엔티티
	 * @param targetDate 보정 생성할 예정 일자
	 * @param zoneId 프로필 소유자 타임존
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

	/**
	 * 목표 상태({@code TAKEN}/{@code SKIPPED}/{@code PENDING})에 따라 약물 잔여 수량 차감·복원과 로그 상태 전이를 적용한다.
	 * {@code TAKEN} 진입 시 1회 복용량을 차감하고 {@code TAKEN}에서 이탈할 때만 복원하며, 그 외 전이는 수량을 유지한다.
	 */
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

	/**
	 * 이전 상태와 목표 상태 중 하나라도 {@code TAKEN}인 경우에만 잔여 수량 변동이 발생함을 판별한다.
	 */
	private boolean willMutateQuantity(IntakeStatus previousStatus, IntakeStatus targetStatus) {
		return targetStatus == IntakeStatus.TAKEN || previousStatus == IntakeStatus.TAKEN;
	}

	/**
	 * 잔여 수량 변동이 수반되는 상태 전이에서만 {@code Medication}에 {@code PESSIMISTIC_WRITE} 잠금을 획득한다.
	 * 프록시를 초기화하지 않고 식별자만 추출해 잠금 쿼리를 호출함으로써, 1차 캐시 스테일 스냅샷으로 인한 Lost Update를 방지한다.
	 */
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

	/**
	 * 2단계 잠금으로 적재한 {@code Medication} 맵에서 엔티티를 우선 반환하고, 수량 비변동 전이는 기존 연관을 사용한다.
	 */
	private Medication resolveMedicationForTransition(IntakeLog log, Map<Long, Medication> lockedMedications) {
		Long medicationId = extractMedicationId(log);
		if (medicationId != null && lockedMedications.containsKey(medicationId)) {
			return lockedMedications.get(medicationId);
		}
		return log.getMedication();
	}

	/**
	 * {@link HibernateProxy}를 초기화(DB SELECT 발생)하지 않고 지연 로더에서 {@code Medication} 식별자만 추출한다.
	 *
	 * <p>잠금 쿼리 실행 전에 {@code Medication}이 {@code JOIN FETCH}나 프록시 초기화로 Hibernate 1차 캐시에
	 * 먼저 올라오면, 이후 {@code SELECT ... FOR UPDATE}가 실행되어도 Hibernate가 DB 최신 행 대신 1차 캐시의
	 * 이전 인스턴스를 그대로 반환해 {@code remainingQuantity} Lost Update가 재발하므로 이 우회를 유지해야 한다.
	 */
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

	/**
	 * 신규 {@code TAKEN} 전이 로그들을 단일 {@code CAREGIVER_TAKEN_ALERT} Web Push 이벤트로 집계 발행한다.
	 *
	 * <p>수신 대상은 프로필 소유자와 알림 수신 동의 공유 보호자이며, 체크를 수행한 본인({@code checker})은 제외한다.
	 * 다건 일괄 체크 시 {@code logId ASC} 기준 대표 약물명과 {@code 외 N건}으로 요약해 중복 알림을 방지하며,
	 * 대상 약물 전체가 비경구 투여경로({@link AdministrationRoute#isNonOral})일 때만 행위 명사를 {@code 사용}으로 표기한다.
	 */
	private void dispatchCaregiverTakenAlert(
			Profile profile,
			User checker,
			List<IntakeLog> newlyTakenLogs
	) {
		if (profile == null || checker == null || newlyTakenLogs == null || newlyTakenLogs.isEmpty()) {
			return;
		}

		// 1. 프로필 소유자와 알림 수신 동의 보호자를 수집한 뒤 체크 수행 본인은 제외한다.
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

		// 2. 대표 로그·공통 그룹명·투여경로별 문구를 조합해 단건·다건 통합 알림 페이로드를 발행한다.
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

	/**
	 * 알림 대상 로그들의 약물이 모두 비어 있지 않은 동일한 {@code groupName}을 공유할 때만 해당 그룹명을 반환한다.
	 */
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

	/**
	 * 트랜잭션 커밋 이후({@code AFTER_COMMIT}) 서버리스 스케줄러 Smart Gate의 다음 발송 시각 캐시를 무효화하는 이벤트를 발행한다.
	 */
	private void publishDueCacheInvalidation(String reason) {
		if (applicationEventPublisher != null) {
			applicationEventPublisher.publishEvent(SchedulerDueCacheInvalidationEvent.of(reason));
		}
	}

	/**
	 * 프로필 소유자의 타임존을 해석하며, 미설정 또는 잘못된 타임존 ID이면 기본값({@code Asia/Seoul})으로 폴백한다.
	 */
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
