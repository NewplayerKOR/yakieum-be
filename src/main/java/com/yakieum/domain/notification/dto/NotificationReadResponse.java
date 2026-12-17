package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.NotificationLog;
import java.time.OffsetDateTime;

/**
 * 인앱 알림 단건 읽음 처리({@code PATCH /api/v1/notifications/{notificationId}/read}) 응답을 담는다
 * (API_SPEC.md 10.8절).
 *
 * <p>이미 읽은 알림을 다시 읽음 처리한 경우에도 최초 읽음 시각({@code readAt})을 유지해 반환한다.
 */
public record NotificationReadResponse(
		Long notificationId,
		boolean read,
		OffsetDateTime readAt
) {

	/**
	 * 읽음 처리가 반영된 {@link NotificationLog} 엔티티에서 단건 읽음 응답 DTO를 생성한다.
	 *
	 * @param log 읽음 상태가 반영된 알림 이력 엔티티
	 * @return 변환된 {@link NotificationReadResponse}
	 */
	public static NotificationReadResponse from(NotificationLog log) {
		return new NotificationReadResponse(log.getId(), log.isRead(), log.getReadAt());
	}
}
