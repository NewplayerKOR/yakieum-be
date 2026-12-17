package com.yakieum.domain.schedule.service;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.event.SchedulerDueCacheInvalidationEvent;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleUpdateRequest;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator.NormalizedScheduleConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하이브리드 복약 스케줄(IntakeSchedule)의 단건·일괄 등록, 조회, 부분 수정, 비활성화와
 * 당일 복약 기록(IntakeLog) 즉시 동기화를 담당하는 서비스이다 (SRS.md 5.1, 5.5, 5.8절, API_SPEC.md 8.1~8.3절).
 *
 * <p>{@link ProfileAccessValidator}를 통해 조회는 {@code VIEWER} 이상, 쓰기·수정은 {@code EDITOR} 이상 RBAC 권한을 강제한다.
 * 스케줄이 생성·수정·비활성화될 때마다 커밋 이후({@code AFTER_COMMIT}) {@link SchedulerDueCacheInvalidationEvent}를 발행해
 * 서버리스 스케줄러의 Redis Smart Gate 캐시가 이전 복용 시각을 유지하지 않도록 무효화한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeScheduleService {

	// 소유 회원의 타임존이 미설정이거나 파싱할 수 없을 때 적용하는 기본 타임존이다.
	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	// 단일 트랜잭션 일괄 등록 요청당 과도한 쓰기 부하를 방지하기 위한 최대 스케줄 건수 상한이다.
	private static final int MAX_BATCH_SCHEDULE_COUNT = 30;

	private final IntakeScheduleRepository intakeScheduleRepository;
	private final MedicationRepository medicationRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 하이브리드 복약 스케줄을 단건 등록하고, 당일이 복용 대상이면 당일 {@code PENDING} 상태의 {@link IntakeLog}를 즉시 보정 생성한다
	 * (POST /api/v1/profiles/{profileId}/schedules).
	 *
	 * <p>일일 배치 실행 시점 이전에도 오늘 복약 체크 화면에 신규 스케줄이 즉시 노출되도록 당일 로그를 선생성하며,
	 * 트랜잭션 커밋 후 스케줄러 Smart Gate 캐시 무효화 이벤트를 발행한다.
	 *
	 * @param userId 등록을 요청한 인증 회원 ID
	 * @param profileId 스케줄을 등록할 대상 프로필 ID
	 * @param request 스케줄 생성 요청 정보
	 * @return 생성된 복약 스케줄 응답
	 * @throws BusinessException EDITOR 미만 권한이거나 약물이 해당 프로필에 없거나 스케줄 설정이 유효하지 않으면 예외를 발생시킨다.
	 */
	@Transactional
	public IntakeScheduleResponse createSchedule(
			Long userId,
			Long profileId,
			IntakeScheduleCreateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = findProfileMedicationOrThrow(request.medicationId(), profileId);
		IntakeSchedule schedule = prepareScheduleEntity(profile, medication, request);

		IntakeSchedule saved = intakeScheduleRepository.save(schedule);
		syncTodayIntakeLog(saved, profile);
		publishDueCacheInvalidation("schedule-create");
		return IntakeScheduleResponse.from(saved);
	}

	/**
	 * 복수 시간대·다건 복약 스케줄(1~30건)을 단일 트랜잭션 경계에서 일괄 검증·생성하고 당일 {@link IntakeLog}를 보정한다
	 * (POST /api/v1/profiles/{profileId}/schedules/batch).
	 *
	 * <p>전 항목의 약물 소유권과 설정 정합성을 저장 전에 먼저 검증해 1건이라도 실패하면 부분 저장 없이 전체 롤백을 보장한다.
	 * 생성 완료 후에는 스케줄러 Smart Gate 캐시를 무효화하는 이벤트를 발행한다.
	 *
	 * @param userId 일괄 등록을 요청한 인증 회원 ID
	 * @param profileId 스케줄을 등록할 대상 프로필 ID
	 * @param request 1~30건의 스케줄 항목을 담은 일괄 생성 요청
	 * @return 일괄 생성 건수와 생성된 스케줄 목록 응답
	 * @throws BusinessException EDITOR 미만 권한이거나 건수 제한(1~30건) 초과, 약물 미존재, 설정 오류 시 예외를 발생시킨다.
	 */
	@Transactional
	public IntakeScheduleBatchCreateResponse createSchedulesBatch(
			Long userId,
			Long profileId,
			IntakeScheduleBatchCreateRequest request
	) {
		// 1단계: EDITOR 이상 권한과 일괄 요청 건수 상한(1~30건)을 검증한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		if (request == null || request.schedules() == null || request.schedules().isEmpty()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "일괄 등록할 스케줄 목록은 최소 1건 이상이어야 합니다.");
		}
		if (request.schedules().size() > MAX_BATCH_SCHEDULE_COUNT) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"복약 스케줄은 한 번에 최대 " + MAX_BATCH_SCHEDULE_COUNT + "건까지 일괄 등록할 수 있습니다."
			);
		}

		// 2단계: 저장 전 전 항목의 약물 소유권(요청 내 캐시로 중복 조회 차단)과 설정 유효성을 검증해 부분 저장 없이 전체 롤백을 보장한다.
		Map<Long, Medication> medicationCache = new HashMap<>();
		List<IntakeSchedule> newSchedules = new ArrayList<>(request.schedules().size());
		for (IntakeScheduleCreateRequest item : request.schedules()) {
			if (item == null || item.medicationId() == null) {
				throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "스케줄 항목과 대상 약물 ID는 필수입니다.");
			}
			Medication medication = medicationCache.computeIfAbsent(
					item.medicationId(),
					medId -> findProfileMedicationOrThrow(medId, profileId)
			);
			newSchedules.add(prepareScheduleEntity(profile, medication, item));
		}

		List<IntakeSchedule> savedSchedules = intakeScheduleRepository.saveAll(newSchedules);

		// 3단계: 소유 회원 타임존 기준 오늘 복용 대상인 스케줄만 모아 당일 PENDING 로그를 일괄 선생성하고 캐시를 무효화한다.
		ZoneId zoneId = resolveZoneId(profile);
		LocalDate today = LocalDate.now(zoneId);
		List<IntakeLog> todayLogs = new ArrayList<>();
		for (IntakeSchedule savedSchedule : savedSchedules) {
			if (savedSchedule.getId() != null && scheduleTimeCalculator.isScheduledOnDate(savedSchedule, today)) {
				todayLogs.add(buildPendingIntakeLog(savedSchedule, profile, today, zoneId));
			}
		}
		if (!todayLogs.isEmpty()) {
			intakeLogRepository.saveAll(todayLogs);
		}
		publishDueCacheInvalidation("schedule-batch-create");

		List<IntakeScheduleResponse> responses = savedSchedules.stream()
				.map(IntakeScheduleResponse::from)
				.toList();
		return IntakeScheduleBatchCreateResponse.of(responses);
	}

	/**
	 * 프로필별 복약 스케줄 목록을 조회한다 (GET /api/v1/profiles/{profileId}/schedules?activeOnly=true&medicationId=...).
	 *
	 * <p>{@code VIEWER} 이상 권한을 검증한 뒤 {@code medication}을 {@code JOIN FETCH}로 함께 로딩해 N+1 쿼리를 방지한다.
	 *
	 * @param userId 조회를 요청한 인증 회원 ID
	 * @param profileId 조회 대상 프로필 ID
	 * @param activeOnly {@code true}이면 활성 스케줄만, {@code false}이면 비활성 스케줄까지 포함하여 조회
	 * @param medicationId 특정 약물로 필터링할 약물 ID(null이면 전체 약물 대상)
	 * @return 조건에 맞는 복약 스케줄 응답 목록
	 * @throws BusinessException 프로필이 없거나 VIEWER 미만 권한이면 예외를 발생시킨다.
	 */
	public List<IntakeScheduleResponse> getSchedules(
			Long userId,
			Long profileId,
			boolean activeOnly,
			Long medicationId
	) {
		profileAccessValidator.validateViewerOrAbove(profileId, userId);

		List<IntakeSchedule> schedules = activeOnly
				? intakeScheduleRepository.findAllWithMedicationByProfileIdAndActive(profileId, true)
				: intakeScheduleRepository.findAllWithMedicationByProfileId(profileId);

		return schedules.stream()
				.filter(schedule -> medicationId == null || schedule.getMedication().getId().equals(medicationId))
				.map(IntakeScheduleResponse::from)
				.toList();
	}

	/**
	 * 복약 스케줄 설정을 부분 수정하고 당일 미체크({@code PENDING}/{@code SNOOZED}) {@link IntakeLog}를 동기화한다
	 * (PATCH /api/v1/profiles/{profileId}/schedules/{scheduleId}).
	 *
	 * <p>요청에서 {@code null}인 필드는 기존 값을 유지하되, {@code scheduleType}이 전환되면 새 유형에 맞지 않는
	 * 전용 필드({@code timeSlot}, {@code intervalHours})를 {@code null}로 정리해 재검증한다.
	 * 당일 이미 복용 확정된 이력({@code TAKEN}, {@code SKIPPED}, {@code MISSED})은 덮어쓰지 않고 보존하며,
	 * 커밋 후 스케줄러 Smart Gate 캐시를 무효화한다.
	 *
	 * @param userId 수정을 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param scheduleId 수정 대상 스케줄 ID
	 * @param request 부분 수정 요청 정보
	 * @return 수정이 반영된 복약 스케줄 응답
	 * @throws BusinessException EDITOR 미만 권한이거나 스케줄이 존재하지 않거나 수정 후 설정이 유효하지 않으면 예외를 발생시킨다.
	 */
	@Transactional
	public IntakeScheduleResponse updateSchedule(
			Long userId,
			Long profileId,
			Long scheduleId,
			IntakeScheduleUpdateRequest request
	) {
		// 1단계: EDITOR 이상 권한과 스케줄 소유 범위를 검증한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		IntakeSchedule schedule = findScheduleOrThrow(scheduleId, profileId);

		// 2단계: 부분 수정 입력을 기존 값과 병합하되, 유형 전환 시 새 유형에 무관한 전용 필드는 null로 정리한다.
		ScheduleType nextType = request.scheduleType() != null
				? request.scheduleType()
				: schedule.getScheduleType();
		TimeSlot nextTimeSlot = request.timeSlot() != null
				? request.timeSlot()
				: (nextType == ScheduleType.TIME_SLOT ? schedule.getTimeSlot() : null);
		MealTiming nextMealTiming = request.mealTiming() != null
				? request.mealTiming()
				: schedule.getMealTiming();
		Integer nextIntervalHours = request.intervalHours() != null
				? request.intervalHours()
				: (nextType == ScheduleType.INTERVAL_HOURS ? schedule.getIntervalHours() : null);
		List<String> nextDaysOfWeek = request.daysOfWeek() != null
				? request.daysOfWeek()
				: ScheduleTimeCalculator.parseDaysOfWeekMask(schedule.getDaysOfWeekMask());
		LocalDate nextStartDate = request.startDate() != null
				? request.startDate()
				: schedule.getStartDate();
		LocalDate nextEndDate = request.endDate() != null
				? request.endDate()
				: schedule.getEndDate();

		LocalTime effectiveCustomTime = resolveCustomTimeForUpdate(schedule, request, nextType);

		// 3단계: 변경 후 설정을 정규화·반영한 뒤 당일 IntakeLog를 동기화하고 스케줄러 캐시를 무효화한다.
		NormalizedScheduleConfig config = scheduleTimeCalculator.validateAndResolve(
				profile,
				nextType,
				nextTimeSlot,
				nextMealTiming,
				effectiveCustomTime,
				nextIntervalHours,
				nextDaysOfWeek,
				nextStartDate,
				nextEndDate
		);

		schedule.updateSchedule(
				config.scheduleType(),
				config.timeSlot(),
				config.mealTiming(),
				config.plannedTime(),
				config.intervalHours(),
				config.daysOfWeekMask(),
				nextStartDate,
				nextEndDate,
				request.alarmEnabled(),
				request.active()
		);

		syncTodayIntakeLog(schedule, profile);
		publishDueCacheInvalidation("schedule-update");
		return IntakeScheduleResponse.from(schedule);
	}

	/**
	 * 복약 스케줄을 비활성화({@code active = false})하고 당일 미체크({@code PENDING}/{@code SNOOZED}) 로그만 정리한다
	 * (DELETE /api/v1/profiles/{profileId}/schedules/{scheduleId}).
	 *
	 * <p>이미 복용 확정된 당일 이력({@code TAKEN}, {@code SKIPPED}, {@code MISSED})은 복약 기록 보존을 위해 삭제하지 않으며,
	 * 커밋 후 스케줄러 Smart Gate 캐시를 무효화한다.
	 *
	 * @param userId 비활성화를 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param scheduleId 비활성화 대상 스케줄 ID
	 * @throws BusinessException EDITOR 미만 권한이거나 스케줄이 해당 프로필에 존재하지 않으면 예외를 발생시킨다.
	 */
	@Transactional
	public void deactivateSchedule(Long userId, Long profileId, Long scheduleId) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		IntakeSchedule schedule = findScheduleOrThrow(scheduleId, profileId);

		schedule.deactivate();
		ZoneId zoneId = resolveZoneId(profile);
		cleanupTodayPendingOrSnoozedLog(schedule.getId(), LocalDate.now(zoneId));
		publishDueCacheInvalidation("schedule-deactivate");
	}

	private Medication findProfileMedicationOrThrow(Long medicationId, Long profileId) {
		return medicationRepository
				.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));
	}

	private IntakeSchedule prepareScheduleEntity(
			Profile profile,
			Medication medication,
			IntakeScheduleCreateRequest request
	) {
		NormalizedScheduleConfig config = scheduleTimeCalculator.validateAndResolve(
				profile,
				request.scheduleType(),
				request.timeSlot(),
				request.mealTiming(),
				request.customPlannedTime(),
				request.intervalHours(),
				request.daysOfWeek(),
				request.startDate(),
				request.endDate()
		);

		return IntakeSchedule.builder()
				.medication(medication)
				.profile(profile)
				.scheduleType(config.scheduleType())
				.timeSlot(config.timeSlot())
				.mealTiming(config.mealTiming())
				.plannedTime(config.plannedTime())
				.intervalHours(config.intervalHours())
				.daysOfWeekMask(config.daysOfWeekMask())
				.startDate(request.startDate())
				.endDate(request.endDate())
				.alarmEnabled(request.alarmEnabled() != null ? request.alarmEnabled() : true)
				.active(true)
				.build();
	}

	private IntakeLog buildPendingIntakeLog(
			IntakeSchedule schedule,
			Profile profile,
			LocalDate scheduledDate,
			ZoneId zoneId
	) {
		OffsetDateTime scheduledDateTime = ZonedDateTime
				.of(scheduledDate, schedule.getPlannedTime(), zoneId)
				.toOffsetDateTime();
		return IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(schedule.getMedication())
				.scheduledDate(scheduledDate)
				.scheduledDateTime(scheduledDateTime)
				.status(IntakeStatus.PENDING)
				.build();
	}

	private IntakeSchedule findScheduleOrThrow(Long scheduleId, Long profileId) {
		return intakeScheduleRepository.findWithMedicationByIdAndProfileId(scheduleId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND));
	}

	// TIME_SLOT 수정 시 customPlannedTime 없이 슬롯이나 식사 타이밍만 바뀌면 null을 반환해 프로필 기준 시각으로 재계산한다.
	// 반대로 슬롯·식사 타이밍 변경이 없으면 기존 plannedTime을 유지해 사용자가 지정했던 커스텀 시각이 덮어쓰이지 않도록 보존한다.
	private LocalTime resolveCustomTimeForUpdate(
			IntakeSchedule schedule,
			IntakeScheduleUpdateRequest request,
			ScheduleType nextType
	) {
		if (request.customPlannedTime() != null) {
			return request.customPlannedTime();
		}
		if (nextType == ScheduleType.TIME_SLOT) {
			boolean slotOrMealChanged = request.timeSlot() != null || request.mealTiming() != null;
			return slotOrMealChanged ? null : schedule.getPlannedTime();
		}
		return schedule.getPlannedTime();
	}

	// 생성·수정 직후 소유 회원 타임존 기준 당일 IntakeLog를 스케줄 상태와 일치시킨다.
	// 당일 복용 대상이면 PENDING 로그를 생성하거나 PENDING/SNOOZED 로그의 예정 시각만 갱신하고,
	// 이미 확정된 이력(TAKEN, SKIPPED, MISSED)은 과거 기록 보존을 위해 변경하지 않는다.
	private void syncTodayIntakeLog(IntakeSchedule schedule, Profile profile) {
		// 영속화 전 ID가 없는 상태(예: 경량 단위 테스트 mock 객체)에서는 불필요한 DB 조회를 건너뛴다.
		if (schedule.getId() == null) {
			return;
		}
		ZoneId zoneId = resolveZoneId(profile);
		LocalDate today = LocalDate.now(zoneId);

		if (scheduleTimeCalculator.isScheduledOnDate(schedule, today)) {
			OffsetDateTime scheduledDateTime = ZonedDateTime
					.of(today, schedule.getPlannedTime(), zoneId)
					.toOffsetDateTime();

			Optional<IntakeLog> existingLogOpt = intakeLogRepository
					.findByScheduleIdAndScheduledDate(schedule.getId(), today);

			if (existingLogOpt.isPresent()) {
				IntakeLog existingLog = existingLogOpt.get();
				if (existingLog.getStatus() == IntakeStatus.PENDING
						|| existingLog.getStatus() == IntakeStatus.SNOOZED) {
					existingLog.updateScheduledDateTime(scheduledDateTime);
				}
			} else {
				intakeLogRepository.save(buildPendingIntakeLog(schedule, profile, today, zoneId));
			}
		} else {
			// 수정 결과 비활성화·기간 제외·요일 제외로 오늘 복용 대상이 아니게 되면 미체크 로그만 정리한다.
			cleanupTodayPendingOrSnoozedLog(schedule.getId(), today);
		}
	}

	// 당일 로그 중 아직 복용 확정 전인 PENDING/SNOOZED 상태만 선별 삭제하고 TAKEN·SKIPPED·MISSED 이력은 보존한다.
	private void cleanupTodayPendingOrSnoozedLog(Long scheduleId, LocalDate today) {
		intakeLogRepository.findByScheduleIdAndScheduledDate(scheduleId, today)
				.ifPresent(existingLog -> {
					if (existingLog.getStatus() == IntakeStatus.PENDING
							|| existingLog.getStatus() == IntakeStatus.SNOOZED) {
						intakeLogRepository.delete(existingLog);
					}
				});
	}

	// 스케줄 변경 트랜잭션 커밋 이후(AFTER_COMMIT) Redis Smart Gate 캐시를 무효화해 알림 누락·오발송을 방지한다.
	// 이벤트 퍼블리셔가 주입되지 않은 경량 단위 테스트 환경에서도 안전하게 동작하도록 null 검사를 둔다.
	private void publishDueCacheInvalidation(String reason) {
		if (applicationEventPublisher != null) {
			applicationEventPublisher.publishEvent(SchedulerDueCacheInvalidationEvent.of(reason));
		}
	}

	// 소유 회원의 설정 타임존을 우선 적용하되, 미설정·공백이거나 유효하지 않은 ZoneId 문자열이면 Asia/Seoul로 폴백한다.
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
