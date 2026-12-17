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
 * 하이브리드 복약 스케줄 상세·목록 조회 응답 DTO이다 (API_SPEC.md 8.1~8.2절).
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
	 * 투여경로({@code administrationRoute})를 생략한 호출자와의 하위 호환을 유지하기 위한 보조 생성자이다.
	 *
	 * <p>투여경로가 지정되지 않으면 기본값 {@link AdministrationRoute#ORAL}로 위임하여 정규 생성자를 호출한다.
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

	/**
	 * {@link IntakeSchedule} 엔티티를 응답 DTO로 변환한다.
	 *
	 * <p>약물 투여경로가 {@code null}이면 기본값 {@link AdministrationRoute#ORAL}로 보정하고,
	 * 쉼표 구분 요일 마스크 문자열을 요일 코드 리스트로 파싱한다.
	 */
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
