package com.phillog.domain.intake.dto;

import java.time.LocalDate;

/**
 * 월간 복약 캘린더 일자별 요약 항목 DTO.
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
