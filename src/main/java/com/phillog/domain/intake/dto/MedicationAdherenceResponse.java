package com.phillog.domain.intake.dto;

/**
 * 약물별 복약 순응도 통계 항목 DTO.
 */
public record MedicationAdherenceResponse(
		Long medicationId,
		String displayName,
		int totalCount,
		int takenCount,
		int missedCount,
		double adherenceRate
) {
}
