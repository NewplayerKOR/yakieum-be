package com.yakieum.domain.medication.service;

import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 활성 정기 복약 스케줄을 기반으로 약물의 1일 평균 소비량, 잔여 소진 일수(D-Day) 및 예상 소진일을 산출하는 계산기 (SRS.md 5.12.3절).
 */
@Component
public class MedicationDepletionCalculator {

	private static final BigDecimal DAYS_PER_WEEK = BigDecimal.valueOf(7);
	private static final BigDecimal HOURS_PER_DAY = BigDecimal.valueOf(24);
	private static final int INTERMEDIATE_SCALE = 6;
	private static final int DISPLAY_SCALE = 2;

	/**
	 * 약물 소진 예측 결과 레코드.
	 */
	public record DepletionEstimate(
			BigDecimal estimatedDailyConsumption,
			Integer daysRemaining,
			LocalDate estimatedDepletionDate
	) {
		public static DepletionEstimate empty() {
			return new DepletionEstimate(null, null, null);
		}
	}

	/**
	 * 대상 약물과 활성 정기 스케줄 목록을 기반으로 소진 예정일(D-Day)을 산출한다.
	 */
	public DepletionEstimate estimate(
			Medication medication,
			List<IntakeSchedule> schedules,
			LocalDate today
	) {
		if (medication == null
				|| today == null
				|| medication.getRemainingQuantity() == null
				|| medication.getDosageAmount() == null
				|| medication.getDosageAmount().compareTo(BigDecimal.ZERO) <= 0
				|| schedules == null
				|| schedules.isEmpty()) {
			return DepletionEstimate.empty();
		}

		BigDecimal totalDailyDoseCount = BigDecimal.ZERO;
		for (IntakeSchedule schedule : schedules) {
			if (!isEffectiveActiveSchedule(schedule, today)) {
				continue;
			}
			totalDailyDoseCount = totalDailyDoseCount.add(calculateScheduleDailyDoseCount(schedule));
		}

		if (totalDailyDoseCount.compareTo(BigDecimal.ZERO) <= 0) {
			return DepletionEstimate.empty();
		}

		BigDecimal exactDailyConsumption = medication.getDosageAmount().multiply(totalDailyDoseCount);
		if (exactDailyConsumption.compareTo(BigDecimal.ZERO) <= 0) {
			return DepletionEstimate.empty();
		}

		BigDecimal estimatedDailyConsumption = exactDailyConsumption.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
		int daysRemaining = medication.getRemainingQuantity()
				.divide(exactDailyConsumption, 0, RoundingMode.FLOOR)
				.intValue();
		LocalDate estimatedDepletionDate = today.plusDays(daysRemaining);

		return new DepletionEstimate(estimatedDailyConsumption, daysRemaining, estimatedDepletionDate);
	}

	private boolean isEffectiveActiveSchedule(IntakeSchedule schedule, LocalDate today) {
		if (schedule == null || !schedule.isActive()) {
			return false;
		}
		return schedule.getEndDate() == null || !schedule.getEndDate().isBefore(today);
	}

	private BigDecimal calculateScheduleDailyDoseCount(IntakeSchedule schedule) {
		ScheduleType type = schedule.getScheduleType();
		if (type == ScheduleType.INTERVAL_HOURS) {
			Integer intervalHours = schedule.getIntervalHours();
			if (intervalHours == null || intervalHours <= 0) {
				return BigDecimal.ZERO;
			}
			return HOURS_PER_DAY.divide(BigDecimal.valueOf(intervalHours), INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
		}

		List<String> activeDays = ScheduleTimeCalculator.parseDaysOfWeekMask(schedule.getDaysOfWeekMask());
		int dayCount = activeDays.size();
		if (dayCount <= 0) {
			return BigDecimal.ZERO;
		}
		if (dayCount >= 7) {
			return BigDecimal.ONE;
		}
		return BigDecimal.valueOf(dayCount).divide(DAYS_PER_WEEK, INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
	}
}
