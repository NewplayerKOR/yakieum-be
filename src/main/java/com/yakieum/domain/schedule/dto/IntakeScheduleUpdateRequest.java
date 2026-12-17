package com.yakieum.domain.schedule.dto;

import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 하이브리드 복약 스케줄 부분 수정(PATCH) 요청 DTO이다 (API_SPEC.md 8.2절).
 *
 * <p>전달된 non-null 항목만 변경 대상으로 반영하며, {@code null} 필드는 기존 스케줄 설정을 유지한다.
 * 단, {@code TIME_SLOT} 유형에서 {@code customPlannedTime} 없이 {@code timeSlot}이나 {@code mealTiming}을 변경하면
 * 프로필 슬롯 기준 시각으로 {@code plannedTime}을 자동 재계산한다.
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
