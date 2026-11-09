package com.phillog.domain.schedule.dto;

import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 하이브리드 복약 스케줄 등록 요청 DTO (API_SPEC.md 8.1절).
 */
public record IntakeScheduleCreateRequest(
		@NotNull(message = "대상 약물 ID는 필수입니다.")
		Long medicationId,

		@NotNull(message = "스케줄 유형은 필수입니다.")
		ScheduleType scheduleType,

		TimeSlot timeSlot,

		MealTiming mealTiming,

		LocalTime customPlannedTime,

		Integer intervalHours,

		List<String> daysOfWeek,

		@NotNull(message = "복용 시작일은 필수입니다.")
		LocalDate startDate,

		LocalDate endDate,

		Boolean alarmEnabled
) {
}
