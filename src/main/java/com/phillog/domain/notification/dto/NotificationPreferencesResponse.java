package com.phillog.domain.notification.dto;

import com.phillog.domain.user.entity.User;
import java.time.LocalTime;

/**
 * 알림 세부 수신 설정 및 방해 금지 시간 조회/수정 응답 DTO (API_SPEC.md 10.5~10.6절).
 */
public record NotificationPreferencesResponse(
		boolean pushEnabled,
		boolean quietHoursEnabled,
		LocalTime quietStartTime,
		LocalTime quietEndTime,
		boolean receiveIntakeReminder,
		boolean receiveMissedAlert,
		boolean receiveCaregiverTakenAlert,
		boolean receiveLowStockAlert,
		String timezone
) {

	public static NotificationPreferencesResponse from(User user) {
		return new NotificationPreferencesResponse(
				user.isPushEnabled(),
				user.isQuietHoursEnabled(),
				user.getQuietStartTime(),
				user.getQuietEndTime(),
				user.isReceiveIntakeReminder(),
				user.isReceiveMissedAlert(),
				user.isReceiveCaregiverTakenAlert(),
				user.isReceiveLowStockAlert(),
				user.getTimezone()
		);
	}
}
