package com.phillog.domain.medication.service;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.service.DrugSafetyWarningEvaluator;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.domain.medication.dto.MedicationCreateRequest;
import com.phillog.domain.medication.dto.MedicationResponse;
import com.phillog.domain.medication.dto.MedicationUpdateRequest;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필별 복용 약물(Medication) CRUD, 잔여 수량 및 맞춤형 주의 배지 관리 서비스 (SRS.md 4.5, 5.2, 5.6절, API_SPEC.md 7.1~7.2절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MedicationService {

	private final MedicationRepository medicationRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final DrugService drugService;
	private final DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;

	/**
	 * 특정 프로필에 복용 약물(공공데이터 연동 약품 또는 수기 입력 약물/영양제)을 등록한다 (POST /api/v1/profiles/{profileId}/medications).
	 */
	@Transactional
	public MedicationResponse createMedication(
			Long userId,
			Long profileId,
			MedicationCreateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();

		DrugCache drugCache = null;
		if (request.itemSeq() != null && !request.itemSeq().isBlank()) {
			drugCache = drugService.getOrSyncDrugCacheByItemSeq(request.itemSeq().trim());
		}

		String normalizedInstructionsMemo = (request.instructionsMemo() != null && !request.instructionsMemo().isBlank())
				? request.instructionsMemo().trim()
				: null;

		Medication medication = Medication.builder()
				.profile(profile)
				.drugCache(drugCache)
				.displayName(request.displayName().trim())
				.dosageAmount(request.dosageAmount())
				.dosageUnit(request.dosageUnit())
				.totalQuantity(request.totalQuantity())
				.remainingQuantity(request.remainingQuantity())
				.instructionsMemo(normalizedInstructionsMemo)
				.active(true)
				.build();

		Medication saved = medicationRepository.save(medication);
		List<DrugWarningResponse> warnings = drugSafetyWarningEvaluator.evaluate(drugCache, profile);
		return MedicationResponse.of(saved, warnings);
	}

	/**
	 * 특정 프로필의 복용 약물 목록을 조회한다 (GET /api/v1/profiles/{profileId}/medications?activeOnly=true).
	 */
	public List<MedicationResponse> getMedications(Long userId, Long profileId, boolean activeOnly) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();

		List<Medication> medications = activeOnly
				? medicationRepository.findAllWithDrugCacheByProfileIdAndActive(profileId, true)
				: medicationRepository.findAllWithDrugCacheByProfileId(profileId);

		return medications.stream()
				.map(medication -> MedicationResponse.of(
						medication,
						drugSafetyWarningEvaluator.evaluate(medication.getDrugCache(), profile)
				))
				.toList();
	}

	/**
	 * 특정 프로필의 복용 약물 상세 정보를 조회한다 (GET /api/v1/profiles/{profileId}/medications/{medicationId}).
	 */
	public MedicationResponse getMedicationDetail(Long userId, Long profileId, Long medicationId) {
		Profile profile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		List<DrugWarningResponse> warnings = drugSafetyWarningEvaluator.evaluate(
				medication.getDrugCache(),
				profile
		);
		return MedicationResponse.of(medication, warnings);
	}

	/**
	 * 특정 프로필의 복용 약물 정보를 부분 수정한다 (PATCH /api/v1/profiles/{profileId}/medications/{medicationId}).
	 */
	@Transactional
	public MedicationResponse updateMedication(
			Long userId,
			Long profileId,
			Long medicationId,
			MedicationUpdateRequest request
	) {
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		if (request.displayName() != null && request.displayName().isBlank()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT, "표시 약품명은 공백일 수 없습니다.");
		}

		String normalizedDisplayName = request.displayName() != null
				? request.displayName().trim()
				: null;

		medication.updateMedication(
				normalizedDisplayName,
				request.dosageAmount(),
				request.dosageUnit(),
				request.totalQuantity(),
				request.remainingQuantity(),
				request.instructionsMemo(),
				request.active()
		);

		if (Boolean.FALSE.equals(request.active())) {
			deactivateLinkedSchedules(medicationId);
		}

		List<DrugWarningResponse> warnings = drugSafetyWarningEvaluator.evaluate(
				medication.getDrugCache(),
				profile
		);
		return MedicationResponse.of(medication, warnings);
	}

	/**
	 * 복용 기록(IntakeLog) 이력 보존을 위해 복용 약물과 연결된 스케줄을 비활성화(Soft Delete) 처리한다 (DELETE /api/v1/profiles/{profileId}/medications/{medicationId}).
	 */
	@Transactional
	public void deactivateMedication(Long userId, Long profileId, Long medicationId) {
		profileAccessValidator.validateEditorOrAbove(profileId, userId);
		Medication medication = findMedicationOrThrow(medicationId, profileId);

		medication.deactivate();
		deactivateLinkedSchedules(medicationId);
	}

	private Medication findMedicationOrThrow(Long medicationId, Long profileId) {
		return medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));
	}

	private void deactivateLinkedSchedules(Long medicationId) {
		List<IntakeSchedule> schedules = intakeScheduleRepository.findByMedicationId(medicationId);
		for (IntakeSchedule schedule : schedules) {
			schedule.deactivate();
		}
	}
}
