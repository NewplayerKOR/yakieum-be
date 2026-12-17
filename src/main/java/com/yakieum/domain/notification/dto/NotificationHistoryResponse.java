package com.yakieum.domain.notification.dto;

import com.yakieum.global.common.PageResponse;

/**
 * 인앱 알림 이력함 조회({@code GET /api/v1/notifications}) 응답 본문을 담는다 (API_SPEC.md 10.7절).
 */
public record NotificationHistoryResponse(
		// unreadOnly 필터 적용 여부와 무관하게 인증 회원의 전체 미읽음 알림 총건수를 반환한다.
		long unreadCount,
		PageResponse<NotificationLogResponse> notifications
) {
}
