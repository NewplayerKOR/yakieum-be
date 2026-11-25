package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.NotificationLog;
import java.time.OffsetDateTime;

/**
 * 인앱 알림 단건 읽음 처리 응답 DTO (API_SPEC.md 10.8절).
 */
public record NotificationReadResponse(
		Long notificationId,
		boolean read,
		OffsetDateTime readAt
) {

	public static NotificationReadResponse from(NotificationLog log) {
		return new NotificationReadResponse(log.getId(), log.isRead(), log.getReadAt());
	}
}
