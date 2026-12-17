package com.yakieum.domain.notification.dto;

import com.yakieum.domain.user.entity.User;
import java.time.LocalTime;

/**
 * 인증 회원의 알림 세부 수신 설정, 방해 금지 시간 및 기준 타임존 조회·수정 응답을 담는다
 * (API_SPEC.md 10.5~10.6절).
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

	/**
	 * {@link User} 엔티티의 현재 알림 수신 토글·방해 금지 시간·타임존 상태를 응답 DTO로 변환한다.
	 *
	 * @param user 알림 설정을 조회할 회원 엔티티
	 * @return 변환된 {@link NotificationPreferencesResponse}
	 */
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
