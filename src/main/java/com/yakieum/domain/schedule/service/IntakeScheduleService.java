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
 * 하이브리드 복약 스케줄(IntakeSchedule) 생성·일괄 등록·조회·수정·비활성화 및 당일 IntakeLog 보정 서비스 (SRS.md 5.1, 5.5, 5.8절, API_SPEC.md 8.1~8.3절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeScheduleService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");
	private static final int MAX_BATCH_SCHEDULE_COUNT = 30;

	private final IntakeScheduleRepository intakeScheduleRepository;
	private final MedicationRepository medicationRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final ScheduleTimeCalculator scheduleTimeCalculator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 하이브리드 복약 스케줄을 등록하고, 당일이 복용 기간 및 요일에 해당하면 당일 IntakeLog(PENDING)를 즉시 보정 생성한다 (POST /api/v1/profiles/{profileId}/schedules).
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
	 * 복수 시간대·다건 복약 스케줄을 단일 트랜잭션 경계에서 일괄 검증·생성하고 당일 IntakeLog를 보정한다 (POST /api/v1/profiles/{profileId}/schedules/batch).
	 */
	@Transactional
	public IntakeScheduleBatchCreateResponse createSchedulesBatch(
			Long userId,
			Long profileId,
			IntakeScheduleBatchCreateRequest request
	) {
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

		// 저장 전 전 항목의 약물 소유권·설정 유효성을 먼저 검증해 1건 실패 시 부분 저장 없이 전체 롤백을 보장한다.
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
	 * 복약 스케줄 설정을 수정하고 당일 미체크(PENDING/SNOOZED) IntakeLog를 동기화한다 (PATCH /api/v1/profiles/{profileId}/schedules/{scheduleId}).
	 */
	@Transactional
	public IntakeScheduleResponse updateSchedule(
			Long userId,
			Long profileId,
			Long scheduleId,
			IntakeScheduleUpdateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		IntakeSchedule schedule = findScheduleOrThrow(scheduleId, profileId);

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
	 * 복약 스케줄을 비활성화(active = false)하고 당일 아직 복용 전인 PENDING/SNOOZED 로그를 정리한다 (DELETE /api/v1/profiles/{profileId}/schedules/{scheduleId}).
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

	private void syncTodayIntakeLog(IntakeSchedule schedule, Profile profile) {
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
			cleanupTodayPendingOrSnoozedLog(schedule.getId(), today);
		}
	}

	private void cleanupTodayPendingOrSnoozedLog(Long scheduleId, LocalDate today) {
		intakeLogRepository.findByScheduleIdAndScheduledDate(scheduleId, today)
				.ifPresent(existingLog -> {
					if (existingLog.getStatus() == IntakeStatus.PENDING
							|| existingLog.getStatus() == IntakeStatus.SNOOZED) {
						intakeLogRepository.delete(existingLog);
					}
				});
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
