package com.yakieum.domain.notification.dto;

/**
 * Web Push 테스트 알림 즉시 발송 및 연동 상태 진단(POST /api/v1/notifications/test) 응답 DTO (API_SPEC.md 10.10절).
 */
public record NotificationTestResponse(
		boolean vapidEnabled,
		boolean pushEnabled,
		boolean quietHoursActive,
		int activeSubscriptionCount,
		int sentCount,
		int failedCount,
		int goneCount
) {
}
