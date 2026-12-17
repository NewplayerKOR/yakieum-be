package com.yakieum.domain.intake.dto;

import com.yakieum.domain.medication.entity.DosageUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 복약 이력 CSV/JSON 백업 내보내기 단건 항목 DTO이다 (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
 *
 * <p>{@code type}은 정기 복약({@code "REGULAR"}) 또는 필요시 복용({@code "PRN"})을 구분한다.
 * {@code PRN} 항목은 예정 시각이 없어 {@code scheduledAt}이 {@code null}이며, {@code status}는 항상 {@code "TAKEN"}이다.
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
