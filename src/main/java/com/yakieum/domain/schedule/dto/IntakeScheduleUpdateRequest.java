package com.yakieum.domain.schedule.dto;

import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 하이브리드 복약 스케줄 수정 요청 DTO (API_SPEC.md 8.2절).
 */
public record IntakeScheduleUpdateRequest(
		ScheduleType scheduleType,
		TimeSlot timeSlot,
		MealTiming mealTiming,
		LocalTime customPlannedTime,
		Integer intervalHours,
		List<String> daysOfWeek,
		LocalDate startDate,
		LocalDate endDate,
		Boolean alarmEnabled,
		Boolean active
) {
}
