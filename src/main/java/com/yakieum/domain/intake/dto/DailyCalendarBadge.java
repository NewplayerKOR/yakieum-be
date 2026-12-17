package com.yakieum.domain.intake.dto;

/**
 * 월간 복약 캘린더의 일자별 달성 상태를 나타내는 배지 Enum이다.
 *
 * <p>판정 우선순위는 일정 없음({@link #NONE}) → 미복용 1건 이상({@link #HAS_MISSED}) →
 * 전량 복용 완료({@link #ALL_TAKEN}) → 일부 복용 또는 진행 중({@link #PARTIAL}) 순으로 적용한다.
 */
public enum DailyCalendarBadge {
	ALL_TAKEN,
	PARTIAL,
	HAS_MISSED,
	NONE
}
