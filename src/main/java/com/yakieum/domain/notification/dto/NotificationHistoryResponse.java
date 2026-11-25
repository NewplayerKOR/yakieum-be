package com.yakieum.domain.notification.dto;

import com.yakieum.global.common.PageResponse;

/**
 * 인앱 알림 이력함 조회 응답 DTO (API_SPEC.md 10.7절).
 */
public record NotificationHistoryResponse(
		long unreadCount,
		PageResponse<NotificationLogResponse> notifications
) {
}
