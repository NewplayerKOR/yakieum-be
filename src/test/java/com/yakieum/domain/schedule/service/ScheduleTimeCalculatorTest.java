package com.yakieum.domain.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator.NormalizedScheduleConfig;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ScheduleTimeCalculator 하이브리드 스케줄 시각 산출 및 요일 필터 검증 단위 테스트.
 */
class ScheduleTimeCalculatorTest {

	private final ScheduleTimeCalculator calculator = new ScheduleTimeCalculator();

	@Test
	@DisplayName("TIME_SLOT 선택 시 프로필 슬롯 시각과 MealTiming(식전 -30분, 식후 +30분) 오프셋을 적용해 plannedTime을 자동 산출한다")
	void calculateTimeSlotWithMealTimingOffsets() {
		Profile profile = createCustomSlotProfile();

		// MORNING(07:30) + AFTER_MEAL(+30m) = 08:00
		NormalizedScheduleConfig morningAfter = calculator.validateAndResolve(
				profile,
				ScheduleType.TIME_SLOT,
				TimeSlot.MORNING,
				MealTiming.AFTER_MEAL,
				null,
				null,
				List.of("MON", "WED", "FRI"),
				LocalDate.of(2026, 11, 1),
				LocalDate.of(2026, 11, 30)
		);
		assertThat(morningAfter.plannedTime()).isEqualTo(LocalTime.of(8, 0));
		assertThat(morningAfter.daysOfWeekMask()).isEqualTo("MON,WED,FRI");

		// LUNCH(12:30) + BEFORE_MEAL(-30m) = 12:00
		NormalizedScheduleConfig lunchBefore = calculator.validateAndResolve(
				profile,
				ScheduleType.TIME_SLOT,
				TimeSlot.LUNCH,
				MealTiming.BEFORE_MEAL,
				null,
				null,
				null,
				LocalDate.of(2026, 11, 1),
				null
		);
		assertThat(lunchBefore.plannedTime()).isEqualTo(LocalTime.of(12, 0));
		assertThat(lunchBefore.daysOfWeekMask()).isEqualTo(IntakeSchedule.ALL_DAYS_MASK);

		// BEDTIME(22:30) 슬롯은 MealTiming 오프셋을 적용하지 않고 기준 시각을 유지한다
		NormalizedScheduleConfig bedtime = calculator.validateAndResolve(
				profile,
				ScheduleType.TIME_SLOT,
				TimeSlot.BEDTIME,
				MealTiming.AFTER_MEAL,
				null,
				null,
				null,
				LocalDate.of(2026, 11, 1),
				null
		);
		assertThat(bedtime.plannedTime()).isEqualTo(LocalTime.of(22, 30));
	}

	@Test
	@DisplayName("TIME_SLOT 선택 시 customPlannedTime이 전달되면 슬롯 계산값 대신 사용자 지정 시각을 우선 적용한다")
	void timeSlotWithCustomPlannedTimeOverridesDefault() {
		Profile profile = createCustomSlotProfile();

		NormalizedScheduleConfig config = calculator.validateAndResolve(
				profile,
				ScheduleType.TIME_SLOT,
				TimeSlot.DINNER,
				MealTiming.AFTER_MEAL,
				LocalTime.of(19, 15),
				null,
				List.of("SUN", "MON"),
				LocalDate.of(2026, 11, 1),
				null
		);

		assertThat(config.plannedTime()).isEqualTo(LocalTime.of(19, 15));
		assertThat(config.daysOfWeekMask()).isEqualTo("MON,SUN");
	}

	@Test
	@DisplayName("EXACT_TIME 및 INTERVAL_HOURS 유형은 customPlannedTime과 intervalHours를 검증하여 정규화한다")
	void validateExactTimeAndIntervalHours() {
		Profile profile = createCustomSlotProfile();

		NormalizedScheduleConfig exact = calculator.validateAndResolve(
				profile,
				ScheduleType.EXACT_TIME,
				TimeSlot.MORNING, // 무시되고 null로 정규화됨
				MealTiming.EMPTY_STOMACH,
				LocalTime.of(6, 0),
				null,
				null,
				LocalDate.of(2026, 11, 1),
				null
		);
		assertThat(exact.timeSlot()).isNull();
		assertThat(exact.plannedTime()).isEqualTo(LocalTime.of(6, 0));

		NormalizedScheduleConfig interval = calculator.validateAndResolve(
				profile,
				ScheduleType.INTERVAL_HOURS,
				null,
				MealTiming.ANYTIME,
				LocalTime.of(8, 0),
				8,
				null,
				LocalDate.of(2026, 11, 1),
				null
		);
		assertThat(interval.plannedTime()).isEqualTo(LocalTime.of(8, 0));
		assertThat(interval.intervalHours()).isEqualTo(8);
	}

	@Test
	@DisplayName("스케줄 유형별 필수값 누락, 종료일 역전, 잘못된 요일 코드 입력 시 SCHEDULE_INVALID_CONFIG(400) 예외가 발생한다")
	void invalidScheduleConfigThrowsException() {
		Profile profile = createCustomSlotProfile();

		// TIME_SLOT에 timeSlot 누락
		assertThatThrownBy(() -> calculator.validateAndResolve(
				profile,
				ScheduleType.TIME_SLOT,
				null,
				MealTiming.AFTER_MEAL,
				null,
				null,
				null,
				LocalDate.of(2026, 11, 1),
				null
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SCHEDULE_INVALID_CONFIG);

		// EXACT_TIME에 customPlannedTime 누락
		assertThatThrownBy(() -> calculator.validateAndResolve(
				profile,
				ScheduleType.EXACT_TIME,
				null,
				MealTiming.ANYTIME,
				null,
				null,
				null,
				LocalDate.of(2026, 11, 1),
				null
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SCHEDULE_INVALID_CONFIG);

		// INTERVAL_HOURS에 intervalHours 누락
		assertThatThrownBy(() -> calculator.validateAndResolve(
				profile,
				ScheduleType.INTERVAL_HOURS,
				null,
				MealTiming.ANYTIME,
				LocalTime.of(8, 0),
				null,
				null,
				LocalDate.of(2026, 11, 1),
				null
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SCHEDULE_INVALID_CONFIG);

		// 종료일이 시작일보다 앞선 경우
		assertThatThrownBy(() -> calculator.validateAndResolve(
				profile,
				ScheduleType.EXACT_TIME,
				null,
				MealTiming.ANYTIME,
				LocalTime.of(8, 0),
				null,
				null,
				LocalDate.of(2026, 11, 10),
				LocalDate.of(2026, 11, 9)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SCHEDULE_INVALID_CONFIG);

		// 잘못된 요일 코드
		assertThatThrownBy(() -> calculator.toDaysOfWeekMask(List.of("MONDAY")))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SCHEDULE_INVALID_CONFIG);
	}

	@Test
	@DisplayName("isScheduledOnDate는 스케줄/약물 활성 상태, 시작~종료 기간, 요일 마스크 포함 여부를 정확히 판정한다")
	void isScheduledOnDateChecksPeriodAndDayOfWeek() {
		Profile profile = createCustomSlotProfile();
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName("타이레놀")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build();

		// 2026-11-09는 월요일(MON), 2026-11-10은 화요일(TUE)
		IntakeSchedule monWedSchedule = IntakeSchedule.builder()
				.medication(medication)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask("MON,WED")
				.startDate(LocalDate.of(2026, 11, 1))
				.endDate(LocalDate.of(2026, 11, 30))
				.active(true)
				.build();

		assertThat(calculator.isScheduledOnDate(monWedSchedule, LocalDate.of(2026, 11, 9))).isTrue();
		assertThat(calculator.isScheduledOnDate(monWedSchedule, LocalDate.of(2026, 11, 10))).isFalse();
		assertThat(calculator.isScheduledOnDate(monWedSchedule, LocalDate.of(2026, 10, 26))).isFalse();
	}

	private Profile createCustomSlotProfile() {
		User owner = User.builder()
				.email("owner@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		return Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.morningSlotTime(LocalTime.of(7, 30))
				.lunchSlotTime(LocalTime.of(12, 30))
				.dinnerSlotTime(LocalTime.of(18, 30))
				.bedtimeSlotTime(LocalTime.of(22, 30))
				.build();
	}
}
