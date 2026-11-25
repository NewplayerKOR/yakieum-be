package com.yakieum.domain.notification.entity;

import java.util.Optional;

/**
 * 인앱 알림 이력 및 Web Push 알림 세부 수신 제어용 알림 유형 열거형 (SRS.md 5.11절).
 */
public enum NotificationType {

	INTAKE_REMINDER,
	INTAKE_SNOOZE_REMINDER,
	CAREGIVER_MISSED_ALERT,
	CAREGIVER_TAKEN_ALERT,
	LOW_STOCK_ALERT;

	/**
	 * 페이로드의 type 문자열에서 NotificationType을 안전하게 파싱한다.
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
