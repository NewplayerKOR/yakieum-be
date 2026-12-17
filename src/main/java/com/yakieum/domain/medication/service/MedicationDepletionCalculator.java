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
 * 활성 정기 복약 스케줄을 기반으로 약물의 1일 평균 소모량, 잔여 소진 일수(D-Day) 및 예상 소진일을 산출하는 계산기이다 (SRS.md 5.12.3절).
 *
 * <p>정기 스케줄 유형별 일평균 복용 횟수 합산에 1회 복용량을 곱해 일일 소모량을 구하며,
 * 잔여 수량 미설정·PRN 등 정기 스케줄 부재·소모량 0 이하 경계 조건에서는 빈 예측치를 반환한다.
 */
@Component
public class MedicationDepletionCalculator {

	private static final BigDecimal DAYS_PER_WEEK = BigDecimal.valueOf(7);
	private static final BigDecimal HOURS_PER_DAY = BigDecimal.valueOf(24);
	// 주간 요일 비율과 시간 간격 나눗셈의 중간 정밀도를 소수점 6자리로 유지해 잔여 일수 오차를 최소화한다.
	private static final int INTERMEDIATE_SCALE = 6;
	private static final int DISPLAY_SCALE = 2;

	/**
	 * 약물 소진 예측 결과를 담는 불변 레코드이다.
	 */
	public record DepletionEstimate(
			BigDecimal estimatedDailyConsumption,
			Integer daysRemaining,
			LocalDate estimatedDepletionDate
	) {
		/**
		 * 소진 예측을 산출할 수 없을 때 모든 필드가 {@code null}인 빈 예측치를 반환한다.
		 */
		public static DepletionEstimate empty() {
			return new DepletionEstimate(null, null, null);
		}
	}

	/**
	 * 대상 약물과 활성 정기 스케줄 목록을 기반으로 1일 평균 소모량과 소진 예정일(D-Day)을 산출한다.
	 *
	 * <p>산출 수식은 다음과 같다:
	 * <ul>
	 *   <li>일일 소모량 = {@code dosageAmount * sum(유효 활성 스케줄별 일평균 복용 횟수)}</li>
	 *   <li>잔여 일수 = {@code floor(remainingQuantity / exactDailyConsumption)} (보수적 조기 알림을 위해 내림 적용)</li>
	 *   <li>예상 소진일 = {@code today.plusDays(daysRemaining)}</li>
	 * </ul>
	 *
	 * @param medication 소진 예측 대상 약물
	 * @param schedules 약물에 연결된 복약 스케줄 목록(정기 스케줄이 없는 PRN 약물은 빈 목록이 전달된다)
	 * @param today 프로필 소유자 타임존 기준 오늘 날짜
	 * @return 산출된 소진 예측치(잔여 수량 미설정·복용량 0 이하·유효 스케줄 부재 시 {@link DepletionEstimate#empty()})
	 */
	public DepletionEstimate estimate(
			Medication medication,
			List<IntakeSchedule> schedules,
			LocalDate today
	) {
		// 잔여 수량 미설정, 1회 복용량 0 이하 또는 활성 정기 스케줄 부재(PRN 포함) 시 예측을 생략한다.
		if (medication == null
				|| today == null
				|| medication.getRemainingQuantity() == null
				|| medication.getDosageAmount() == null
				|| medication.getDosageAmount().compareTo(BigDecimal.ZERO) <= 0
				|| schedules == null
				|| schedules.isEmpty()) {
			return DepletionEstimate.empty();
		}

		// 만료되지 않은 활성 스케줄의 일평균 복용 횟수를 모두 합산한다.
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

		// 표시용 일일 소모량은 소수점 2자리로 반올림하되, 잔여 일수는 정밀도를 보존한 exactDailyConsumption으로 내림 계산한다.
		BigDecimal estimatedDailyConsumption = exactDailyConsumption.setScale(DISPLAY_SCALE, RoundingMode.HALF_UP);
		int daysRemaining = medication.getRemainingQuantity()
				.divide(exactDailyConsumption, 0, RoundingMode.FLOOR)
				.intValue();
		LocalDate estimatedDepletionDate = today.plusDays(daysRemaining);

		return new DepletionEstimate(estimatedDailyConsumption, daysRemaining, estimatedDepletionDate);
	}

	// 비활성 스케줄이거나 종료일(endDate)이 기준일보다 이전인 만료 스케줄을 소모량 계산에서 제외한다.
	private boolean isEffectiveActiveSchedule(IntakeSchedule schedule, LocalDate today) {
		if (schedule == null || !schedule.isActive()) {
			return false;
		}
		return schedule.getEndDate() == null || !schedule.getEndDate().isBefore(today);
	}

	// INTERVAL_HOURS는 24/intervalHours, TIME_SLOT·EXACT_TIME은 활성 요일 수 기반(매일 1회, 주간 일부 요일 dayCount/7)으로 일평균 횟수를 계산한다.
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
