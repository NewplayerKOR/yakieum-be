package com.yakieum.domain.medication.dto;

import com.yakieum.domain.medication.entity.MedicationRefillLog;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 약물 리필 등록 및 이력 조회 응답 DTO (API_SPEC.md 12.4~12.5절).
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
