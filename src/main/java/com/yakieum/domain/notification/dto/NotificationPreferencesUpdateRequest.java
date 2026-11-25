package com.yakieum.domain.notification.dto;

import java.time.LocalTime;

/**
 * 알림 세부 수신 설정 및 방해 금지 시간 부분 수정 요청 DTO (API_SPEC.md 10.6절).
 */
public record NotificationPreferencesUpdateRequest(
		Boolean pushEnabled,
		Boolean quietHoursEnabled,
		LocalTime quietStartTime,
		LocalTime quietEndTime,
		Boolean receiveIntakeReminder,
		Boolean receiveMissedAlert,
		Boolean receiveCaregiverTakenAlert,
		Boolean receiveLowStockAlert
) {
}
