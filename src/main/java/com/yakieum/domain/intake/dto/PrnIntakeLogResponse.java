package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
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
		AdministrationRoute administrationRoute,
		OffsetDateTime takenAt,
		String checkedByUserName,
		String note,
		boolean safetyOverride,
		BigDecimal remainingQuantity
) {

	/**
	 * Phase 10~12 하위 호환용 생성자(투여경로 기본값 ORAL 적용).
	 */
	public PrnIntakeLogResponse(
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
		this(
				prnLogId,
				profileId,
				medicationId,
				medicationName,
				medicationGroupName,
				dosageAmount,
				dosageUnit,
				AdministrationRoute.ORAL,
				takenAt,
				checkedByUserName,
				note,
				safetyOverride,
				remainingQuantity
		);
	}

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
				medication.getAdministrationRoute() != null
						? medication.getAdministrationRoute()
						: AdministrationRoute.ORAL,
				log.getTakenAt(),
				log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
				log.getNote(),
				log.isSafetyOverride(),
				medication.getRemainingQuantity()
		);
	}
}
