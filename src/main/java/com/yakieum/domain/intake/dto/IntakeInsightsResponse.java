package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 복약 스트릭(연속 달성일) 및 취약 시간대 패턴 인사이트 응답 DTO (SRS.md 5.13절 F10, API_SPEC.md 13.2절).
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
