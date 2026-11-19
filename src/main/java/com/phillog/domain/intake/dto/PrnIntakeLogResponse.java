package com.phillog.domain.intake.dto;

import com.phillog.domain.intake.entity.PrnIntakeLog;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 필요시 복용(PRN) 기록 단건 응답 DTO (API_SPEC.md 12.1~12.2절).
 */
public record PrnIntakeLogResponse(
		Long prnLogId,
		Long profileId,
		Long medicationId,
		String medicationName,
		String medicationGroupName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		OffsetDateTime takenAt,
		String checkedByUserName,
		String note,
		boolean safetyOverride,
		BigDecimal remainingQuantity
) {

	public static PrnIntakeLogResponse from(PrnIntakeLog log) {
		Medication medication = log.getMedication();
		return new PrnIntakeLogResponse(
				log.getId(),
				log.getProfile().getId(),
				medication.getId(),
				medication.getDisplayName(),
				medication.getGroupName(),
				log.getDosageAmount(),
				medication.getDosageUnit(),
				log.getTakenAt(),
				log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
				log.getNote(),
				log.isSafetyOverride(),
				medication.getRemainingQuantity()
		);
	}
}
