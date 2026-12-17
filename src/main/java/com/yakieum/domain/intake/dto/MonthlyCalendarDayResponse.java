package com.yakieum.domain.intake.dto;

import java.time.LocalDate;

/**
 * 월간 복약 캘린더의 개별 일자 요약 항목 DTO이다.
 *
 * <p>{@code PENDING}과 {@code SNOOZED}는 {@code totalCount}에만 합산되며, {@code adherenceRate}는
 * {@code totalCount} 대비 {@code takenCount} 비율(%)의 소수 첫째 자리 반올림 값이다.
 */
public record MonthlyCalendarDayResponse(
		LocalDate date,
		int totalCount,
		int takenCount,
		int missedCount,
		int skippedCount,
		double adherenceRate,
		DailyCalendarBadge dailyBadge
) {
}
