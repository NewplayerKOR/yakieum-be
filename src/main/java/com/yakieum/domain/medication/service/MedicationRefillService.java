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
 * 약물 재처방·리필 수량 가산, 감사 이력 기록 및 소진 예측 재계산을 담당하는 서비스이다 (SRS.md 5.12.3절, API_SPEC.md 12.4~12.5절).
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
	 * 약물 재처방·리필 수량을 가산하고 감사 이력을 기록한다 (POST /api/v1/profiles/{profileId}/medications/{medicationId}/refill).
	 *
	 * <p>리필 반영 시 {@link Medication#applyRefill}이 잔여 수량(및 선택적으로 보유 총량)을 갱신하고
	 * {@code lastLowStockAlertDate}를 초기화하여 다음 소진 주기에 저재고 알림이 정상 발송되도록 한다.
	 *
	 * @param userId 리필을 기록하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param medicationId 리필 대상 약물 ID
	 * @param request 추가 수량, 보유 총량 동반 가산 여부, 메모를 담은 요청 DTO
	 * @return 저장된 리필 이력과 갱신된 예상 소진일을 포함한 응답 DTO
	 * @throws BusinessException 편집 권한이 없거나 약물 또는 기록 회원을 찾을 수 없으면 예외를 발생시킨다.
	 */
	@Transactional
	public MedicationRefillLogResponse refillMedication(
			Long userId,
			Long profileId,
			Long medicationId,
			MedicationRefillRequest request
	) {
		// 1. 프로필 편집 권한, 대상 약물 및 기록 회원의 존재 여부를 검증한다.
		Profile profile = profileAccessValidator.validateEditorOrAbove(profileId, userId).profile();
		Medication medication = medicationRepository.findWithDrugCacheByIdAndProfileId(medicationId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.MEDICATION_NOT_FOUND));

		User recorder = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		// 2. 감사 이력용 변경 전 잔여 수량을 보존한 뒤 리필 수량을 가산하고 저재고 알림 발송 일자를 초기화한다.
		BigDecimal previousRemaining = medication.getRemainingQuantity();
		BigDecimal newRemaining = medication.applyRefill(
				request.addedQuantity(),
				request.resolveUpdateTotalQuantity()
		);

		// 3. 프로필 소유자 타임존 기준 시각으로 MedicationRefillLog 감사 이력을 저장한다.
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

		// 4. 갱신된 잔여 수량과 활성 스케줄을 바탕으로 예상 소진일을 재계산해 반환한다.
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
	 *
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param medicationId 조회 대상 약물 ID
	 * @return 현재 시점 소진 예측치가 함께 반영된 리필 이력 목록
	 * @throws BusinessException 조회 권한이 없거나 대상 약물이 존재하지 않으면 예외를 발생시킨다.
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

	// 프로필 소유자 타임존 미설정 또는 유효하지 않은 ZoneId 문자열이면 기본값 Asia/Seoul로 폴백한다.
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
