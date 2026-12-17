package com.yakieum.domain.schedule.entity;

/**
 * 하이브리드 복약 스케줄의 시각 산출 및 반복 방식을 구분하는 Enum이다.
 *
 * <p>각 유형별 필수 입력 필드와 정규화 규칙은 {@code ScheduleTimeCalculator}에서 강제한다.
 */
public enum ScheduleType {
	/**
	 * 아침·점심·저녁·취침전 생활 시간대 슬롯({@link TimeSlot})을 기준으로 복용 시각을 산출하는 유형이다.
	 */
	TIME_SLOT,

	/**
	 * 생활 슬롯과 무관하게 사용자가 지정한 절대 시각({@code HH:mm})에 복용하는 유형이다.
	 */
	EXACT_TIME,

	/**
	 * 초회 복용 시각({@code plannedTime})으로부터 지정한 시간 간격(1~24시간)마다 반복하는 유형이다.
	 */
	INTERVAL_HOURS
}
