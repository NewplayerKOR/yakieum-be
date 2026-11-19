package com.phillog.domain.medication.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.service.MedicationDepletionCalculator.DepletionEstimate;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * MedicationDepletionCalculator 단위 테스트 (요일 마스크, INTERVAL_HOURS, 복합 스케줄, 엣지 케이스).
 */
class MedicationDepletionCalculatorTest {

	private final MedicationDepletionCalculator calculator = new MedicationDepletionCalculator();

	@Test
	@DisplayName("매일 2회(아침/저녁) TIME_SLOT 스케줄과 1회 1정 기준 일평균 2.00정 및 소진 D-Day가 정확히 계산된다")
	void estimateDailyTwoSlotSchedules() {
		LocalDate today = LocalDate.of(2026, 11, 19);
		Medication medication = buildMedication("1.00", "15.00");
		IntakeSchedule morning = buildTimeSlotSchedule(TimeSlot.MORNING, "MON,TUE,WED,THU,FRI,SAT,SUN", today, null);
		IntakeSchedule dinner = buildTimeSlotSchedule(TimeSlot.DINNER, "MON,TUE,WED,THU,FRI,SAT,SUN", today, null);

		DepletionEstimate estimate = calculator.estimate(medication, List.of(morning, dinner), today);

		assertThat(estimate.estimatedDailyConsumption()).isEqualByComparingTo("2.00");
		assertThat(estimate.daysRemaining()).isEqualTo(7);
		assertThat(estimate.estimatedDepletionDate()).isEqualTo(LocalDate.of(2026, 11, 26));
	}

	@Test
	@DisplayName("주 3회(월/수/금) 요일 마스크 스케줄은 3/7일 기준으로 일평균 소비량과 소진 D-Day(내림)를 산출한다")
	void estimateWeekdayMaskSchedule() {
		LocalDate today = LocalDate.of(2026, 11, 19);
		Medication medication = buildMedication("1.00", "3.00");
		IntakeSchedule mwf = buildTimeSlotSchedule(TimeSlot.MORNING, "MON,WED,FRI", today, null);

		DepletionEstimate estimate = calculator.estimate(medication, List.of(mwf), today);

		assertThat(estimate.estimatedDailyConsumption()).isEqualByComparingTo("0.43");
		assertThat(estimate.daysRemaining()).isEqualTo(7);
		assertThat(estimate.estimatedDepletionDate()).isEqualTo(LocalDate.of(2026, 11, 26));
	}

	@Test
	@DisplayName("INTERVAL_HOURS(8시간 간격) 스케줄은 24/8=3회/일로 일평균 소비량과 소진일을 산출한다")
	void estimateIntervalHoursSchedule() {
		LocalDate today = LocalDate.of(2026, 11, 19);
		Medication medication = buildMedication("1.50", "18.00");
		IntakeSchedule interval = IntakeSchedule.builder()
				.scheduleType(ScheduleType.INTERVAL_HOURS)
				.mealTiming(MealTiming.ANYTIME)
				.plannedTime(LocalTime.of(8, 0))
				.intervalHours(8)
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today)
				.active(true)
				.build();

		DepletionEstimate estimate = calculator.estimate(medication, List.of(interval), today);

		assertThat(estimate.estimatedDailyConsumption()).isEqualByComparingTo("4.50");
		assertThat(estimate.daysRemaining()).isEqualTo(4);
		assertThat(estimate.estimatedDepletionDate()).isEqualTo(LocalDate.of(2026, 11, 23));
	}

	@Test
	@DisplayName("활성 스케줄이 없거나 remainingQuantity가 null이면 모든 소진 예측 필드는 null이다")
	void estimateReturnsEmptyWhenNoScheduleOrNullRemaining() {
		LocalDate today = LocalDate.of(2026, 11, 19);
		Medication withRemaining = buildMedication("1.00", "10.00");
		Medication withoutRemaining = buildMedication("1.00", null);
		IntakeSchedule morning = buildTimeSlotSchedule(TimeSlot.MORNING, IntakeSchedule.ALL_DAYS_MASK, today, null);

		DepletionEstimate noSchedule = calculator.estimate(withRemaining, List.of(), today);
		DepletionEstimate noRemaining = calculator.estimate(withoutRemaining, List.of(morning), today);

		assertThat(noSchedule.estimatedDailyConsumption()).isNull();
		assertThat(noSchedule.daysRemaining()).isNull();
		assertThat(noSchedule.estimatedDepletionDate()).isNull();

		assertThat(noRemaining.estimatedDailyConsumption()).isNull();
		assertThat(noRemaining.daysRemaining()).isNull();
		assertThat(noRemaining.estimatedDepletionDate()).isNull();
	}

	private Medication buildMedication(String dosageAmount, String remainingQuantity) {
		return Medication.builder()
				.displayName("혈압약")
				.dosageAmount(new BigDecimal(dosageAmount))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(remainingQuantity != null ? new BigDecimal(remainingQuantity) : null)
				.active(true)
				.build();
	}

	private IntakeSchedule buildTimeSlotSchedule(
			TimeSlot slot,
			String mask,
			LocalDate startDate,
			LocalDate endDate
	) {
		return IntakeSchedule.builder()
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(slot)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.daysOfWeekMask(mask)
				.startDate(startDate)
				.endDate(endDate)
				.active(true)
				.build();
	}
}
