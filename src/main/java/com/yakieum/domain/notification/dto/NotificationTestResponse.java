package com.yakieum.domain.notification.dto;

/**
 * Web Push 테스트 알림 즉시 발송 및 연동 상태 진단({@code POST /api/v1/notifications/test}) 응답을 담는다
 * (API_SPEC.md 10.10절).
 */
public record NotificationTestResponse(
		boolean vapidEnabled,
		boolean pushEnabled,
		// 현재 시각이 회원의 방해 금지 시간대인지 진단용으로 노출하며 테스트 발송 자체는 억제하지 않는다.
		boolean quietHoursActive,
		int activeSubscriptionCount,
		int sentCount,
		int failedCount,
		// Push 서비스가 HTTP 404/410을 응답해 만료 감지 후 자동 비활성화된 구독 건수이다.
		int goneCount
) {
}
