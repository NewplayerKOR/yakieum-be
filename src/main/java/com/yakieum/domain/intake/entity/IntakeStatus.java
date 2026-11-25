package com.yakieum.domain.intake.entity;

/**
 * 일일 복약 기록의 상태 구분 Enum.
 */
public enum IntakeStatus {
	/**
	 * 복용 예정(체크 전).
	 */
	PENDING,

	/**
	 * 다시 알림(Snooze) 대기 상태.
	 */
	SNOOZED,

	/**
	 * 복용 완료.
	 */
	TAKEN,

	/**
	 * 의도적 건너뜀.
	 */
	SKIPPED,

	/**
	 * 유예 시간 경과로 인한 자동 미복용 판정.
	 */
	MISSED
}
