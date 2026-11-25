package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 복약 상태 변경 결과 응답 DTO (API_SPEC.md 9.2절).
 */
public record IntakeStatusUpdateResponse(
		Long logId,
		IntakeStatus previousStatus,
		IntakeStatus currentStatus,
		OffsetDateTime actualTakenAt,
		Long checkedByUserId,
		String checkedByUserName,
		BigDecimal medicationRemainingQuantity,
		boolean lowStockWarning
) {

	public static IntakeStatusUpdateResponse of(IntakeLog log, IntakeStatus previousStatus) {
		Medication medication = log.getMedication();
		return new IntakeStatusUpdateResponse(
				log.getId(),
				previousStatus,
				log.getStatus(),
				log.getActualTakenAt(),
				log.getCheckedByUser() != null ? log.getCheckedByUser().getId() : null,
				log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
				medication.getRemainingQuantity(),
				MedicationResponse.isLowStock(
						medication.getRemainingQuantity(),
						medication.getDosageAmount()
				)
		);
	}
}
