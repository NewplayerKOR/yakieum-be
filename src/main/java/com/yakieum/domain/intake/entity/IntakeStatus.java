package com.yakieum.domain.intake.entity;

/**
 * 일일 정기 복약 기록({@link IntakeLog})의 생명주기 상태를 정의하는 열거형이다.
 *
 * <p>최초 생성 시 {@code PENDING}으로 시작해 사용자 체크({@code TAKEN}, {@code SKIPPED}),
 * 다시 알림({@code SNOOZED}), 또는 스케줄러 자동 판정({@code MISSED})으로 전이되며,
 * 체크 취소 시 다시 {@code PENDING}으로 롤백할 수 있다.
 */
public enum IntakeStatus {
	/**
	 * 복용 예정(체크 전) 상태이다.
	 */
	PENDING,

	/**
	 * 다시 알림(Snooze)이 설정되어 다음 재알림 발송을 대기 중인 상태이다.
	 */
	SNOOZED,

	/**
	 * 실제 복용이 완료되어 체크된 상태이다.
	 */
	TAKEN,

	/**
	 * 사용자가 의도적으로 복용을 건너뛴 상태이다.
	 */
	SKIPPED,

	/**
	 * 복용 예정 시각 기준 프로필의 유예 시간({@code missedThresholdMinutes})이 경과해
	 * 스케줄러가 자동 미복용으로 판정한 상태이다.
	 */
	MISSED
}
