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
 * 하이브리드 복약 스케줄(TIME_SLOT, EXACT_TIME, INTERVAL_HOURS)의 복용 예정 시각 산출,
 * 유형별 설정 유효성 검증 및 요일 마스크(daysOfWeekMask) 변환·매칭을 담당하는 도메인 컴포넌트이다 (SRS.md 5.1절).
 *
 * <p>스케줄 생성·수정 시 입력 파라미터를 {@link NormalizedScheduleConfig}로 정규화하고,
 * 특정 일자의 복용 대상 여부 판정({@link #isScheduledOnDate})과 프로필 슬롯 기반 시각 계산을 제공한다.
 */
@Component
public class ScheduleTimeCalculator {

	// 식전(BEFORE_MEAL, -30분)과 식후(AFTER_MEAL, +30분) 예정 시각 산출 시 적용하는 기본 오프셋(분)이다.
	public static final long MEAL_TIMING_OFFSET_MINUTES = 30L;

	// 요일 마스크 직렬화 시 입력 순서와 무관하게 항상 동일한 표준 순서를 유지하기 위한 요일 코드 목록이다.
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
	 * 스케줄 유형별 필수 입력과 허용 범위를 검증하고 정규화된 스케줄 설정을 산출한다.
	 *
	 * <p>복용 종료일({@code endDate})은 지정된 경우 시작일({@code startDate})과 같거나 이후여야 하며,
	 * {@code mealTiming}이 생략되면 {@link MealTiming#ANYTIME}, {@code daysOfWeek}가 {@code null}이면
	 * 전체 요일({@link IntakeSchedule#ALL_DAYS_MASK})로 보정한다.
	 * 선택한 {@code scheduleType}에 해당하지 않는 전용 필드({@code timeSlot}, {@code intervalHours})는 {@code null}로 정리한다.
	 *
	 * @param profile 생활 슬롯 기준 시각을 보유한 대상 프로필
	 * @param scheduleType 복약 스케줄 유형(필수)
	 * @param timeSlot 생활 시간대 슬롯({@link ScheduleType#TIME_SLOT}에서 필수)
	 * @param mealTiming 식사 연동 복용 타이밍(null이면 {@link MealTiming#ANYTIME} 적용)
	 * @param customPlannedTime 사용자 지정 복용 시각({@code EXACT_TIME}·{@code INTERVAL_HOURS} 필수, {@code TIME_SLOT} 선택 덮어쓰기)
	 * @param intervalHours 반복 시간 간격({@link ScheduleType#INTERVAL_HOURS}에서 1~24 범위 필수)
	 * @param daysOfWeek 복용 요일 코드 목록(null이면 전체 요일, 빈 목록이면 예외 발생)
	 * @param startDate 복용 시작일(필수)
	 * @param endDate 복용 종료일(null이면 무기한)
	 * @return 검증과 유형별 정규화가 완료된 스케줄 설정 레코드
	 * @throws BusinessException 필수값 누락, 기간 역전, 유효하지 않은 요일·간격이면 {@link ErrorCode#SCHEDULE_INVALID_CONFIG}를 발생시킨다.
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
	 * 요일 코드 목록(["MON", "WED", ...])을 검증·중복 제거하고 표준 순서(MON~SUN)의 쉼표 문자열("MON,WED")로 변환한다.
	 *
	 * <p>{@code null}은 요일 미지정으로 간주해 전체 요일({@link IntakeSchedule#ALL_DAYS_MASK})을 반환하지만,
	 * 빈 리스트는 명시적으로 복용 요일이 없는 잘못된 입력으로 판단해 예외를 발생시킨다.
	 *
	 * @param daysOfWeek 클라이언트가 전달한 요일 코드 목록
	 * @return 표준 순서로 정렬된 쉼표 구분 요일 마스크 문자열
	 * @throws BusinessException 빈 리스트이거나 지원하지 않는 요일 코드가 포함되면 {@link ErrorCode#SCHEDULE_INVALID_CONFIG}를 발생시킨다.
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
			// 시스템 기본 로케일에 따른 대문자 변환 오류(예: 터키어 로케일)를 방지하기 위해 Locale.ROOT를 사용한다.
			String upper = rawDay.trim().toUpperCase(Locale.ROOT);
			if (!ORDERED_DAY_CODES.contains(upper)) {
				throw new BusinessException(
						ErrorCode.SCHEDULE_INVALID_CONFIG,
						"지원하지 않는 요일 코드입니다: " + rawDay
				);
			}
			normalizedSet.add(upper);
		}

		// 입력 순서가 달라도 DB 저장값과 비교 결과가 일관되도록 표준 요일 순서(MON~SUN)로 재정렬한다.
		List<String> sortedDays = new ArrayList<>();
		for (String code : ORDERED_DAY_CODES) {
			if (normalizedSet.contains(code)) {
				sortedDays.add(code);
			}
		}
		return String.join(",", sortedDays);
	}

	/**
	 * DB에 저장된 쉼표 구분 요일 마스크 문자열을 요일 코드 리스트로 파싱한다.
	 *
	 * <p>저장값이 {@code null}이거나 공백이면 안전 폴백으로 전체 요일(MON~SUN) 목록을 반환한다.
	 *
	 * @param daysOfWeekMask DB에 저장된 쉼표 구분 요일 마스크 문자열
	 * @return 파싱된 요일 코드 목록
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
	 * 특정 스케줄이 지정된 날짜({@code targetDate})에 복용 대상인지 판정한다 (SRS.md 5.5절).
	 *
	 * <p>스케줄과 연결된 약물이 모두 활성({@code active = true})이고, {@code targetDate}가 복용 기간
	 * {@code [startDate, endDate]}(양 끝 포함, {@code endDate}가 {@code null}이면 상한 없음) 내에 있으며,
	 * 해당 날짜의 요일이 {@code daysOfWeekMask}에 포함되어 있을 때만 {@code true}를 반환한다.
	 *
	 * @param schedule 판정 대상 복약 스케줄
	 * @param targetDate 복용 여부를 확인할 기준 일자
	 * @return 지정 일자에 복용 대상이면 {@code true}, 아니면 {@code false}
	 */
	public boolean isScheduledOnDate(IntakeSchedule schedule, LocalDate targetDate) {
		if (schedule == null || targetDate == null) {
			return false;
		}
		if (!schedule.isActive()) {
			return false;
		}
		// 스케줄이 활성이더라도 상위 약물이 중단(active = false)된 상태면 복용 대상에서 제외한다.
		if (schedule.getMedication() != null && !schedule.getMedication().isActive()) {
			return false;
		}
		// 시작일과 종료일은 모두 포함(inclusive) 경계로 판정한다.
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
	 * 프로필의 생활 슬롯 기준 시각과 {@link MealTiming} 오프셋을 조합해 예정 시각({@code plannedTime})을 계산한다 (SRS.md 5.1절).
	 *
	 * <p>식사 연동 슬롯({@code MORNING}, {@code LUNCH}, {@code DINNER})에서는 {@link MealTiming#BEFORE_MEAL}에 -30분,
	 * {@link MealTiming#AFTER_MEAL}에 +30분을 적용하며, {@code WITH_MEAL}·{@code EMPTY_STOMACH}·{@code ANYTIME}은
	 * 슬롯 기준 시각을 그대로 사용한다. {@link TimeSlot#BEDTIME}은 식사와 무관하므로 오프셋을 적용하지 않는다.
	 *
	 * @param profile 4개 생활 슬롯 기준 시각을 보유한 프로필
	 * @param timeSlot 대상 생활 시간대 슬롯
	 * @param mealTiming 식사 연동 복용 타이밍(null이면 기준 시각 그대로 반환)
	 * @return 계산된 복용 예정 시각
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

		// 취침전(BEDTIME) 슬롯은 식사 시각과 무관하므로 MealTiming 오프셋을 적용하지 않는다.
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

		// TIME_SLOT 유형이라도 customPlannedTime이 명시되면 슬롯 자동 계산 시각 대신 사용자 지정 시각을 우선 적용한다.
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
	 * 검증 및 유형별 정규화가 완료되어 {@link IntakeSchedule} 생성·수정에 반영되는 불변 스케줄 설정 레코드이다.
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
