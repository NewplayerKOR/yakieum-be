package com.phillog.domain.intake.dto;

/**
 * 시간대 슬롯별 복약 순응도·누락률 인사이트 항목 DTO (SRS.md 5.13절 F10, API_SPEC.md 13.2절).
 */
public record TimeSlotInsightResponse(
		String timeSlot,
		int totalCount,
		int takenCount,
		int missedCount,
		int skippedCount,
		double adherenceRate,
		double missRate
) {
}
