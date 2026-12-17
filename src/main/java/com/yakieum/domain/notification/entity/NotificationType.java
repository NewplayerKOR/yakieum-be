package com.yakieum.domain.notification.entity;

import java.util.Optional;

/**
 * 인앱 알림 이력 분류와 사용자별 알림 세부 수신 토글 제어에 사용하는 알림 유형 Enum이다 (SRS.md 5.11절).
 */
public enum NotificationType {

	// 정시 복약 예정 알림이다.
	INTAKE_REMINDER,
	// 스누즈 이후 재발송하는 다시 알림이다(수신 토글은 복약 알림 설정을 공유한다).
	INTAKE_SNOOZE_REMINDER,
	// 복약 유예 시간 경과로 미복용(MISSED) 전환 시 보호자에게 발송하는 경고 알림이다.
	CAREGIVER_MISSED_ALERT,
	// 피보호자의 복약 완료 시 보호자에게 발송하는 케어 알림이다.
	CAREGIVER_TAKEN_ALERT,
	// 정기 약품 잔여 일수 임박 시 발송하는 소진 임박 알림이다.
	LOW_STOCK_ALERT;

	/**
	 * 페이로드의 {@code data.type} 값에서 {@link NotificationType}을 안전하게 파싱한다.
	 * 문자열이 아니거나 공백이거나 미등록 코드({@code TEST_NOTIFICATION} 등)이면 예외를 던지지 않고
	 * {@link Optional#empty()}를 반환해 인앱 이력 적재 분기를 안전하게 처리한다.
	 *
	 * @param rawType 페이로드에서 추출한 원시 알림 유형 값
	 * @return 파싱된 {@link NotificationType} 또는 미등록·유효하지 않은 경우 빈 {@link Optional}
	 */
	public static Optional<NotificationType> fromCode(Object rawType) {
		if (!(rawType instanceof String code) || code.isBlank()) {
			return Optional.empty();
		}
		try {
			return Optional.of(NotificationType.valueOf(code.trim()));
		} catch (IllegalArgumentException ignored) {
			return Optional.empty();
		}
	}
}
