package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.NotificationLog;
import com.yakieum.domain.notification.entity.NotificationType;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 인앱 알림 이력함 단건 항목 응답 DTO (API_SPEC.md 10.7절).
 */
public record NotificationLogResponse(
		Long notificationId,
		Long profileId,
		NotificationType notificationType,
		String title,
		String body,
		String url,
		Map<String, Object> payload,
		boolean read,
		OffsetDateTime readAt,
		OffsetDateTime createdAt
) {

	public static NotificationLogResponse from(NotificationLog log, Map<String, Object> payload) {
		return new NotificationLogResponse(
				log.getId(),
				log.getProfileId(),
				log.getNotificationType(),
				log.getTitle(),
				log.getBody(),
				log.getUrl(),
				payload != null ? payload : Map.of(),
				log.isRead(),
				log.getReadAt(),
				log.getCreatedAt()
		);
	}
}
