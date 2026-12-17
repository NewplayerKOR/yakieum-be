package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 복약 스트릭(연속 달성일) 및 취약 시간대 패턴 인사이트 응답 DTO이다 (SRS.md 5.13절 F10, API_SPEC.md 13.2절).
 *
 * <p>달성일은 해당 일자에 예정된 복약 기록이 1건 이상이고 전량 {@code TAKEN}인 날짜로 정의한다.
 * {@code weakestTimeSlot}은 순응도가 가장 낮은 시간대 슬롯({@code MORNING}, {@code LUNCH}, {@code DINNER},
 * {@code BEDTIME}, {@code OTHER})이며, 조회 기간에 기록이 없으면 {@code null}이다.
 */
public record IntakeInsightsResponse(
		Long profileId,
		LocalDate startDate,
		LocalDate endDate,
		int currentStreakDays,
		int longestStreakDays,
		String weakestTimeSlot,
		List<TimeSlotInsightResponse> byTimeSlot
) {
}
