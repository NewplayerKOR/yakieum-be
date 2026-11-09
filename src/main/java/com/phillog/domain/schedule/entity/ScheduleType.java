package com.phillog.domain.schedule.entity;

/**
 * 하이브리드 복약 스케줄 유형 구분 Enum.
 */
public enum ScheduleType {
	/**
	 * 아침/점심/저녁/취침전 등 생활 슬롯 기반 스케줄.
	 */
	TIME_SLOT,

	/**
	 * 특정 절대 시각(HH:mm) 지정 스케줄.
	 */
	EXACT_TIME,

	/**
	 * 초회 시각으로부터 N시간 간격 반복 스케줄.
	 */
	INTERVAL_HOURS
}
