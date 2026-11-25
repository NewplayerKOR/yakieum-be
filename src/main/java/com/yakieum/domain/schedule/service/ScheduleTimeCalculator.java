package com.yakieum.domain.schedule.service;

import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 하이브리드 복약 스케줄(TIME_SLOT, EXACT_TIME, INTERVAL_HOURS)의 시각 산출,
 * 설정 유효성 검증 및 복용 요일(daysOfWeekMask) 변환·매칭을 담당하는 도메인 컴포넌트 (SRS.md 5.1절).
 */
@Component
public class ScheduleTimeCalculator {

	public static final long MEAL_TIMING_OFFSET_MINUTES = 30L;

	private static final List<String> ORDERED_DAY_CODES = List.of(
			"MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"
	);

	private static final Map<DayOfWeek, String> DAY_OF_WEEK_TO_CODE = Map.of(
			DayOfWeek.MONDAY, "MON",
			DayOfWeek.TUESDAY, "TUE",
			DayOfWeek.WEDNESDAY, "WED",
			DayOfWeek.THURSDAY, "THU",
			DayOfWeek.FRIDAY, "FRI",
			DayOfWeek.SATURDAY, "SAT",
			DayOfWeek.SUNDAY, "SUN"
	);

	/**
	 * 스케줄 유형별 설정 유효성을 검증하고 정규화된 스케줄 파라미터(plannedTime, timeSlot, mealTiming, intervalHours)를 산출한다.
	 */
	public NormalizedScheduleConfig validateAndResolve(
			Profile profile,
			ScheduleType scheduleType,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			LocalTime customPlannedTime,
			Integer intervalHours,
			List<String> daysOfWeek,
			LocalDate startDate,
			LocalDate endDate
	) {
		if (scheduleType == null || startDate == null) {
			throw new BusinessException(ErrorCode.SCHEDULE_INVALID_CONFIG);
		}
		if (endDate != null && endDate.isBefore(startDate)) {
			throw new BusinessException(
					ErrorCode.SCHEDULE_INVALID_CONFIG,
					"복용 종료일은 시작일 이후여야 합니다."
			);
		}

		MealTiming resolvedMealTiming = mealTiming != null ? mealTiming : MealTiming.ANYTIME;
		String resolvedDaysOfWeekMask = toDaysOfWeekMask(daysOfWeek);

		return switch (scheduleType) {
			case TIME_SLOT -> resolveTimeSlotSchedule(
					profile,
					timeSlot,
					resolvedMealTiming,
					customPlannedTime,
					resolvedDaysOfWeekMask
			);
			case EXACT_TIME -> resolveExactTimeSchedule(
					resolvedMealTiming,
					customPlannedTime,
					resolvedDaysOfWeekMask
			);
			case INTERVAL_HOURS -> resolveIntervalHoursSchedule(
					resolvedMealTiming,
					customPlannedTime,
					intervalHours,
					resolvedDaysOfWeekMask
			);
		};
	}

	/**
	 * 요일 코드 리스트(["MON", "WED", ...])를 검증하고 표준 순서 쉼표 문자열("MON,WED")로 변환한다.
	 * null이 전달되면 전체 요일(ALL_DAYS_MASK)을 반환한다.
	 */
	public String toDaysOfWeekMask(List<String> daysOfWeek) {
		if (daysOfWeek == null) {
			return IntakeSchedule.ALL_DAYS_MASK;
		}
		if (daysOfWeek.isEmpty()) {
			throw new BusinessException(
					ErrorCode.SCHEDULE_INVALID_CONFIG,
					"복용 요일은 최소 1개 이상 선택해야 합니다."
			);
		}

		Set<String> normalizedSet = new LinkedHashSet<>();
		for (String rawDay : daysOfWeek) {
			if (rawDay == null || rawDay.isBlank()) {
				throw new BusinessException(ErrorCode.SCHEDULE_INVALID_CONFIG, "유효하지 않은 요일 코드입니다.");
			}
			String upper = rawDay.trim().toUpperCase(Locale.ROOT);
			if (!ORDERED_DAY_CODES.contains(upper)) {
				throw new BusinessException(
						ErrorCode.SCHEDULE_INVALID_CONFIG,
						"지원하지 않는 요일 코드입니다: " + rawDay
				);
			}
			normalizedSet.add(upper);
		}

		List<String> sortedDays = new ArrayList<>();
		for (String code : ORDERED_DAY_CODES) {
			if (normalizedSet.contains(code)) {
				sortedDays.add(code);
			}
		}
		return String.join(",", sortedDays);
	}

	/**
	 * DB에 저장된 쉼표 구분 요일 마스크 문자열을 리스트로 변환한다.
	 */
	public static List<String> parseDaysOfWeekMask(String daysOfWeekMask) {
		if (daysOfWeekMask == null || daysOfWeekMask.isBlank()) {
			return ORDERED_DAY_CODES;
		}
		return Arrays.stream(daysOfWeekMask.split(","))
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.toList();
	}

	/**
	 * 특정 스케줄이 지정된 날짜(targetDate)에 복용 대상인지 판정한다 (SRS.md 5.5절).
	 */
	public boolean isScheduledOnDate(IntakeSchedule schedule, LocalDate targetDate) {
		if (schedule == null || targetDate == null) {
			return false;
		}
		if (!schedule.isActive()) {
			return false;
		}
		if (schedule.getMedication() != null && !schedule.getMedication().isActive()) {
			return false;
		}
		if (targetDate.isBefore(schedule.getStartDate())) {
			return false;
		}
		if (schedule.getEndDate() != null && targetDate.isAfter(schedule.getEndDate())) {
			return false;
		}

		String dayCode = DAY_OF_WEEK_TO_CODE.get(targetDate.getDayOfWeek());
		List<String> activeDays = parseDaysOfWeekMask(schedule.getDaysOfWeekMask());
		return activeDays.contains(dayCode);
	}

	/**
	 * 프로필의 슬롯 기준 시각과 식전/식후 구분을 바탕으로 계획 시각(plannedTime)을 계산한다 (SRS.md 5.1절).
	 */
	public LocalTime calculateSlotPlannedTime(
			Profile profile,
			TimeSlot timeSlot,
			MealTiming mealTiming
	) {
		LocalTime baseSlotTime = switch (timeSlot) {
			case MORNING -> profile.getMorningSlotTime();
			case LUNCH -> profile.getLunchSlotTime();
			case DINNER -> profile.getDinnerSlotTime();
			case BEDTIME -> profile.getBedtimeSlotTime();
		};

		if (timeSlot == TimeSlot.BEDTIME || mealTiming == null) {
			return baseSlotTime;
		}

		return switch (mealTiming) {
			case BEFORE_MEAL -> baseSlotTime.minusMinutes(MEAL_TIMING_OFFSET_MINUTES);
			case AFTER_MEAL -> baseSlotTime.plusMinutes(MEAL_TIMING_OFFSET_MINUTES);
			case WITH_MEAL, EMPTY_STOMACH, ANYTIME -> baseSlotTime;
		};
	}

	private NormalizedScheduleConfig resolveTimeSlotSchedule(
			Profile profile,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			LocalTime customPlannedTime,
			String daysOfWeekMask
	) {
		if (timeSlot == null) {
			throw new BusinessException(
					ErrorCode.SCHEDULE_INVALID_CONFIG,
					"TIME_SLOT 스케줄 유형에는 timeSlot 지정이 필수입니다."
			);
		}

		LocalTime plannedTime = customPlannedTime != null
				? customPlannedTime
				: calculateSlotPlannedTime(profile, timeSlot, mealTiming);

		return new NormalizedScheduleConfig(
				ScheduleType.TIME_SLOT,
				timeSlot,
				mealTiming,
				plannedTime,
				null,
				daysOfWeekMask
		);
	}

	private NormalizedScheduleConfig resolveExactTimeSchedule(
			MealTiming mealTiming,
			LocalTime customPlannedTime,
			String daysOfWeekMask
	) {
		if (customPlannedTime == null) {
			throw new BusinessException(
					ErrorCode.SCHEDULE_INVALID_CONFIG,
					"EXACT_TIME 스케줄 유형에는 customPlannedTime 지정이 필수입니다."
			);
		}

		return new NormalizedScheduleConfig(
				ScheduleType.EXACT_TIME,
				null,
				mealTiming,
				customPlannedTime,
				null,
				daysOfWeekMask
		);
	}

	private NormalizedScheduleConfig resolveIntervalHoursSchedule(
			MealTiming mealTiming,
			LocalTime customPlannedTime,
			Integer intervalHours,
			String daysOfWeekMask
	) {
		if (customPlannedTime == null || intervalHours == null || intervalHours < 1 || intervalHours > 24) {
			throw new BusinessException(
					ErrorCode.SCHEDULE_INVALID_CONFIG,
					"INTERVAL_HOURS 스케줄 유형에는 customPlannedTime 및 1~24시간 범위의 intervalHours 지정이 필수입니다."
			);
		}

		return new NormalizedScheduleConfig(
				ScheduleType.INTERVAL_HOURS,
				null,
				mealTiming,
				customPlannedTime,
				intervalHours,
				daysOfWeekMask
		);
	}

	/**
	 * 검증 및 계산이 완료된 정규화 스케줄 설정 레코드.
	 */
	public record NormalizedScheduleConfig(
			ScheduleType scheduleType,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			LocalTime plannedTime,
			Integer intervalHours,
			String daysOfWeekMask
	) {
	}
}
