package com.yakieum.domain.intake.dto;

/**
 * 시간대 슬롯별 복약 순응도·누락률 인사이트 항목 DTO이다 (SRS.md 5.13절 F10, API_SPEC.md 13.2절).
 *
 * <p>{@code timeSlot}은 {@code MORNING}, {@code LUNCH}, {@code DINNER}, {@code BEDTIME} 또는
 * 시간대 미지정 스케줄을 묶는 {@code OTHER} 값을 가진다.
 * {@code adherenceRate}와 {@code missRate}는 각각 {@code totalCount} 대비 {@code takenCount}, {@code missedCount} 비율(%)의 소수 첫째 자리 반올림 값이다.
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
