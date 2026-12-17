package com.yakieum.domain.schedule.entity;

/**
 * {@link ScheduleType#TIME_SLOT} 스케줄에서 참조하는 일일 생활 시간대 슬롯 구분 Enum이다.
 *
 * <p>각 상수는 {@code Profile}에 설정된 4개 기준 시각({@code morningSlotTime}, {@code lunchSlotTime},
 * {@code dinnerSlotTime}, {@code bedtimeSlotTime})에 매핑된다.
 * {@link #BEDTIME}은 식사와 무관한 슬롯이므로 {@link MealTiming} 오프셋(±30분)을 적용하지 않고 기준 시각을 그대로 사용한다.
 */
public enum TimeSlot {
	MORNING,
	LUNCH,
	DINNER,
	BEDTIME
}
