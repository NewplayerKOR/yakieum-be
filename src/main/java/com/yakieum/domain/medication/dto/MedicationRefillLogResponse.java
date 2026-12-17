package com.yakieum.domain.medication.dto;

import com.yakieum.domain.medication.entity.MedicationRefillLog;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 약물 리필 등록 및 리필 이력 조회 응답 DTO이다 (API_SPEC.md 12.4~12.5절).
 */
public record MedicationRefillLogResponse(
		Long refillLogId,
		Long medicationId,
		BigDecimal addedQuantity,
		BigDecimal previousRemaining,
		BigDecimal newRemaining,
		Integer daysRemaining,
		LocalDate estimatedDepletionDate,
		String recordedByUserName,
		String memo,
		OffsetDateTime refilledAt
) {

	/**
	 * 리필 이력 엔티티와 소진 예측치를 조합해 응답 DTO를 생성한다.
	 * 예측치나 기록 회원(탈퇴 시)이 {@code null}이면 해당 필드를 {@code null}로 매핑한다.
	 */
	public static MedicationRefillLogResponse of(
			MedicationRefillLog log,
			DepletionEstimate estimate
	) {
		return new MedicationRefillLogResponse(
				log.getId(),
				log.getMedication().getId(),
				log.getAddedQuantity(),
				log.getPreviousRemaining(),
				log.getNewRemaining(),
				estimate != null ? estimate.daysRemaining() : null,
				estimate != null ? estimate.estimatedDepletionDate() : null,
				log.getRecordedByUser() != null ? log.getRecordedByUser().getName() : null,
				log.getMemo(),
				log.getRefilledAt()
		);
	}
}
