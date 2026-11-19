package com.phillog.domain.notification.dto;

/**
 * 인앱 알림 전체 일괄 읽음 처리 응답 DTO (API_SPEC.md 10.9절).
 */
public record NotificationReadAllResponse(
		int updatedCount
) {
}
