package com.phillog.domain.schedule.entity;

/**
 * 식사 전후 복용 타이밍 구분 Enum.
 */
public enum MealTiming {
	/**
	 * 식전 30분 (-30분 오프셋).
	 */
	BEFORE_MEAL,

	/**
	 * 식후 30분 (+30분 오프셋).
	 */
	AFTER_MEAL,

	/**
	 * 식사 직후 또는 식중 (+0분).
	 */
	WITH_MEAL,

	/**
	 * 공복 (+0분).
	 */
	EMPTY_STOMACH,

	/**
	 * 식사 무관 (+0분).
	 */
	ANYTIME
}
