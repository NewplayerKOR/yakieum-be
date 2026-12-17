package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.NotificationLog;
import com.yakieum.domain.notification.entity.NotificationType;
import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 인앱 알림 이력함의 단건 항목 응답을 담는다 (API_SPEC.md 10.7절).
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

	/**
	 * {@link NotificationLog} 엔티티와 역직렬화된 부가 페이로드 맵으로 응답 DTO를 생성한다.
	 * {@code payload}가 {@code null}이면 빈 맵({@link Map#of()})으로 대체해 응답 스키마의 null 안전성을 보장한다.
	 *
	 * @param log     인앱 알림 이력 엔티티
	 * @param payload JSON 역직렬화된 부가 페이로드 맵({@code null} 허용)
	 * @return 변환된 {@link NotificationLogResponse}
	 */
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
