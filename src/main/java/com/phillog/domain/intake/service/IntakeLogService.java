package com.phillog.domain.intake.service;

import com.phillog.domain.intake.dto.DailyIntakeChecklistResponse;
import com.phillog.domain.intake.dto.IntakeSnoozeRequest;
import com.phillog.domain.intake.dto.IntakeSnoozeResponse;
import com.phillog.domain.intake.dto.IntakeStatusUpdateRequest;
import com.phillog.domain.intake.dto.IntakeStatusUpdateResponse;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.schedule.service.ScheduleTimeCalculator;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 일자별 복약 체크리스트(IntakeLog) On-Demand 보정 조회, 3단계 상태 전이(TAKEN/SKIPPED/PENDING 롤백),
 * 약물 잔여 수량 차감·복원 및 다시 알림(Snooze) 관리 서비스 (SRS.md 5.2~5.5절, API_SPEC.md 9.1~9.3절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntakeLogService {

	public static final int MAX_SNOOZE_COUNT = 3;
	private static final Set<Integer> ALLOWED_SNOOZE_MINUTES = Set.of(10, 30);
	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");

	private final IntakeLogRepository intakeLogRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final ScheduleTimeCalculator scheduleTimeCalculator;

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
	 */
	@Transactional
	public IntakeStatusUpdateResponse updateIntakeStatus(
			Long userId,
			Long profileId,
			Long logId,
			IntakeStatusUpdateRequest request
	) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);
		User checker = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		IntakeLog log = findIntakeLogOrThrow(logId, profileId);
		IntakeStatus previousStatus = log.getStatus();
		IntakeStatus targetStatus = request.status();

		if (targetStatus == null
				|| previousStatus == targetStatus
				|| targetStatus == IntakeStatus.SNOOZED
				|| targetStatus == IntakeStatus.MISSED) {
			throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		String normalizedNote = (request.note() != null && !request.note().isBlank())
				? request.note().trim()
				: null;

		switch (targetStatus) {
			case TAKEN -> {
				log.getMedication().deductQuantity();
				log.markTaken(checker, request.actualTakenAt(), normalizedNote);
			}
			case SKIPPED -> {
				if (previousStatus == IntakeStatus.TAKEN) {
					log.getMedication().restoreQuantity();
				}
				log.markSkipped(checker, normalizedNote);
			}
			case PENDING -> {
				if (previousStatus == IntakeStatus.TAKEN) {
					log.getMedication().restoreQuantity();
				}
				log.resetToPending();
			}
			default -> throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		return IntakeStatusUpdateResponse.of(log, previousStatus);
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

		IntakeLog log = findIntakeLogOrThrow(logId, profileId);
		if (log.getStatus() != IntakeStatus.PENDING && log.getStatus() != IntakeStatus.SNOOZED) {
			throw new BusinessException(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		}

		if (log.getSnoozeCount() >= MAX_SNOOZE_COUNT) {
			throw new BusinessException(ErrorCode.INTAKE_SNOOZE_LIMIT_EXCEEDED);
		}

		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime nextSnoozeAt = OffsetDateTime.now(zoneId).plusMinutes(request.snoozeMinutes());
		log.snooze(nextSnoozeAt);

		return IntakeSnoozeResponse.of(log, MAX_SNOOZE_COUNT);
	}

	/**
	 * 지정된 일자(targetDate)에 유효한 활성 스케줄 중 아직 생성되지 않은 IntakeLog를 On-Demand 보정 생성한다.
	 */
	public void materializeLogsForDateIfNeeded(Profile profile, LocalDate targetDate, ZoneId zoneId) {
		List<IntakeSchedule> activeSchedules = intakeScheduleRepository
				.findAllWithMedicationByProfileIdAndActive(profile.getId(), true);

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
		}
	}

	private IntakeLog findIntakeLogOrThrow(Long logId, Long profileId) {
		return intakeLogRepository.findWithDetailsByIdAndProfileId(logId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INTAKE_LOG_NOT_FOUND));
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
