package com.yakieum.domain.schedule.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 하이브리드 복약 스케줄 상세·목록 응답 DTO (API_SPEC.md 8.1~8.2절).
 */
public record IntakeScheduleResponse(
		Long scheduleId,
		Long profileId,
		Long medicationId,
		String medicationDisplayName,
		String medicationGroupName,
		AdministrationRoute administrationRoute,
		ScheduleType scheduleType,
		TimeSlot timeSlot,
		MealTiming mealTiming,
		@JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm:ss")
		LocalTime plannedTime,
		Integer intervalHours,
		List<String> daysOfWeek,
		LocalDate startDate,
		LocalDate endDate,
		boolean alarmEnabled,
		boolean active
) {

	/**
	 * Phase 01~12 하위 호환용 생성자(투여경로 기본값 ORAL 적용).
	 */
	public IntakeScheduleResponse(
			Long scheduleId,
			Long profileId,
			Long medicationId,
			String medicationDisplayName,
			String medicationGroupName,
			ScheduleType scheduleType,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			LocalTime plannedTime,
			Integer intervalHours,
			List<String> daysOfWeek,
			LocalDate startDate,
			LocalDate endDate,
			boolean alarmEnabled,
			boolean active
	) {
		this(
				scheduleId,
				profileId,
				medicationId,
				medicationDisplayName,
				medicationGroupName,
				AdministrationRoute.ORAL,
				scheduleType,
				timeSlot,
				mealTiming,
				plannedTime,
				intervalHours,
				daysOfWeek,
				startDate,
				endDate,
				alarmEnabled,
				active
		);
	}

	public static IntakeScheduleResponse from(IntakeSchedule schedule) {
		return new IntakeScheduleResponse(
				schedule.getId(),
				schedule.getProfile().getId(),
				schedule.getMedication().getId(),
				schedule.getMedication().getDisplayName(),
				schedule.getMedication().getGroupName(),
				schedule.getMedication().getAdministrationRoute() != null
						? schedule.getMedication().getAdministrationRoute()
						: AdministrationRoute.ORAL,
				schedule.getScheduleType(),
				schedule.getTimeSlot(),
				schedule.getMealTiming(),
				schedule.getPlannedTime(),
				schedule.getIntervalHours(),
				ScheduleTimeCalculator.parseDaysOfWeekMask(schedule.getDaysOfWeekMask()),
				schedule.getStartDate(),
				schedule.getEndDate(),
				schedule.isAlarmEnabled(),
				schedule.isActive()
		);
	}
}
