package com.yakieum.domain.medication.service;

import com.yakieum.domain.medication.dto.MedicationRefillLogResponse;
import com.yakieum.domain.medication.dto.MedicationRefillRequest;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.entity.MedicationRefillLog;
import com.yakieum.domain.medication.repository.MedicationRefillLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 약물 재처방·리필 등록 및 이력 조회 서비스 (SRS.md 5.12.3절, API_SPEC.md 12.4~12.5절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MedicationRefillService {

	private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Seoul");

	private final MedicationRepository medicationRepository;
	private final MedicationRefillLogRepository medicationRefillLogRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final MedicationDepletionCalculator depletionCalculator;

	/**
	 * 약물 재처방·리필 수량을 가산하고 이력을 기록한다 (POST /api/v1/profiles/{profileId}/medications/{medicationId}/refill).
	 */
	@Transactional
	public MedicationRefillLogResponse refillMedication(
			Long userId,
			Long profileId,
			Long medicationId,
			MedicationRefillRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));

		User recorder = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		BigDecimal previousRemaining = medication.getRemainingQuantity();
		BigDecimal newRemaining = medication.applyRefill(
				request.addedQuantity(),
				request.resolveUpdateTotalQuantity()
		);

		ZoneId zoneId = resolveZoneId(profile);
		OffsetDateTime refilledAt = OffsetDateTime.now(zoneId);

		MedicationRefillLog saved = medicationRefillLogRepository.save(MedicationRefillLog.builder()
				.profile(profile)
				.medication(medication)
				.recordedByUser(recorder)
				.addedQuantity(request.addedQuantity())
				.previousRemaining(previousRemaining)
				.newRemaining(newRemaining)
				.refilledAt(refilledAt)
				.memo(normalizeMemo(request.memo()))
				.build());

		List<IntakeSchedule> activeSchedules = intakeScheduleRepository.findByMedicationIdAndActiveTrue(medicationId);
		DepletionEstimate estimate = depletionCalculator.estimate(
				medication,
				activeSchedules,
				refilledAt.toLocalDate()
		);

		return MedicationRefillLogResponse.of(saved, estimate);
	}

	/**
	 * 특정 약물의 리필 이력을 최신순(refilledAt DESC, id DESC)으로 조회한다 (GET /api/v1/profiles/{profileId}/medications/{medicationId}/refills).
	 */
	public List<MedicationRefillLogResponse> getRefillLogs(
			Long userId,
			Long profileId,
			Long medicationId
	) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		Medication medication = medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));

		ZoneId zoneId = resolveZoneId(profile);
		List<IntakeSchedule> activeSchedules = intakeScheduleRepository.findByMedicationIdAndActiveTrue(medicationId);
		DepletionEstimate currentEstimate = depletionCalculator.estimate(
				medication,
				activeSchedules,
				LocalDate.now(zoneId)
		);

		return medicationRefillLogRepository
				.findAllWithRecordedByUserByMedicationIdAndProfileId(medicationId, profileId)
				.stream()
				.map(log -> MedicationRefillLogResponse.of(log, currentEstimate))
				.toList();
	}

	private String normalizeMemo(String memo) {
		return (memo != null && !memo.isBlank()) ? memo.trim() : null;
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
