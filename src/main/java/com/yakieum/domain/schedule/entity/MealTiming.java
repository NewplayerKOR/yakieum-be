package com.yakieum.domain.schedule.entity;

/**
 * 식사 시점과 연동되는 복용 타이밍 구분 Enum이다.
 *
 * <p>{@link ScheduleType#TIME_SLOT} 스케줄 중 식사 연동 슬롯({@link TimeSlot#MORNING}, {@link TimeSlot#LUNCH},
 * {@link TimeSlot#DINNER})의 예정 시각을 자동 계산할 때 오프셋 산출 기준으로 사용한다.
 */
public enum MealTiming {
	/**
	 * 식전 30분 복용 타이밍이며, 슬롯 기준 시각에서 30분을 차감(-30분 오프셋)한다.
	 */
	BEFORE_MEAL,

	/**
	 * 식후 30분 복용 타이밍이며, 슬롯 기준 시각에 30분을 가산(+30분 오프셋)한다.
	 */
	AFTER_MEAL,

	/**
	 * 식사 직후 또는 식중 복용 타이밍이며, 별도 오프셋 없이 슬롯 기준 시각을 유지한다.
	 */
	WITH_MEAL,

	/**
	 * 공복 복용 타이밍이며, 별도 오프셋 없이 슬롯 기준 시각을 유지한다.
	 */
	EMPTY_STOMACH,

	/**
	 * 식사와 무관한 복용 타이밍이며, 요청에서 생략될 때 기본값으로 적용하고 오프셋 없이 기준 시각을 유지한다.
	 */
	ANYTIME
}
