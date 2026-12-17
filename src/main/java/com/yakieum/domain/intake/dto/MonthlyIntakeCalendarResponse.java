package com.yakieum.domain.intake.dto;

import java.util.List;

/**
 * 프로필별 월간 복약 캘린더 달성 요약 응답 DTO이다 (API_SPEC.md 9.4절).
 *
 * <p>{@code days}는 요청 연({@code year}: 2000~2100)·월({@code month}: 1~12)의 1일부터 말일까지
 * 기록이 없는 날짜({@link DailyCalendarBadge#NONE})를 포함해 모든 일자를 순서대로 반환한다.
 */
public record MonthlyIntakeCalendarResponse(
		Long profileId,
		int year,
		int month,
		List<MonthlyCalendarDayResponse> days
) {
}
