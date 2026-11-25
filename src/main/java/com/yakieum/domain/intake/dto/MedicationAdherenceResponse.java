package com.yakieum.domain.intake.dto;

/**
 * 약물별 복약 순응도 통계 항목 DTO (API_SPEC.md 9.5절).
 */
public record MedicationAdherenceResponse(
		Long medicationId,
		String displayName,
		String groupName,
		int totalCount,
		int takenCount,
		int missedCount,
		double adherenceRate
) {
}
