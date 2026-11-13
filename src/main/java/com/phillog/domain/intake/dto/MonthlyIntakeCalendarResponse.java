package com.phillog.domain.intake.dto;

import java.util.List;

/**
 * 월간 복약 캘린더 달성 요약 응답 DTO (API_SPEC.md 9.4절).
 */
public record MonthlyIntakeCalendarResponse(
		Long profileId,
		int year,
		int month,
		List<MonthlyCalendarDayResponse> days
) {
}
