package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;

/**
 * 다건 복약 상태 일괄 변경 결과 개별 항목 DTO (API_SPEC.md 9.2-1절).
 */
public record IntakeBatchStatusItemResponse(
		Long logId,
		IntakeStatus previousStatus,
		IntakeStatus currentStatus,
		boolean alreadyUpdated,
		BigDecimal medicationRemainingQuantity,
		boolean lowStockWarning
) {

	public static IntakeBatchStatusItemResponse of(
			IntakeLog log,
			IntakeStatus previousStatus,
			boolean alreadyUpdated
	) {
		Medication medication = log.getMedication();
		return new IntakeBatchStatusItemResponse(
				log.getId(),
				previousStatus,
				log.getStatus(),
				alreadyUpdated,
				medication.getRemainingQuantity(),
				MedicationResponse.isLowStock(
						medication.getRemainingQuantity(),
						medication.getDosageAmount()
				)
		);
	}
}
