package com.yakieum.domain.intake.dto;

/**
 * 기간별 복약 순응도 통계 내 개별 약물 집계 항목 DTO이다 (API_SPEC.md 9.5절).
 *
 * <p>{@code adherenceRate}는 해당 약물의 {@code totalCount} 대비 {@code takenCount} 비율(%)의 소수 첫째 자리 반올림 값이다.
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
