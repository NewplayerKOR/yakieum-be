package com.yakieum.domain.notification.dto;

/**
 * 인앱 알림 전체 일괄 읽음 처리({@code PATCH /api/v1/notifications/read-all}) 응답을 담는다 (API_SPEC.md 10.9절).
 * 이번 요청으로 미읽음에서 읽음으로 전환된 알림 건수({@code updatedCount})를 반환한다.
 */
public record NotificationReadAllResponse(
		int updatedCount
) {
}
