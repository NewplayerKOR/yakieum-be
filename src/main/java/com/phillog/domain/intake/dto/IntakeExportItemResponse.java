package com.phillog.domain.intake.dto;

import com.phillog.domain.medication.entity.DosageUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 복약 이력 CSV/JSON 내보내기 단건 항목 DTO (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
 */
public record IntakeExportItemResponse(
		String type,
		LocalDate date,
		OffsetDateTime scheduledAt,
		OffsetDateTime actualTakenAt,
		String medicationName,
		String groupName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		String status,
		String checkedByUserName,
		String note
) {
}
