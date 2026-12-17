package com.yakieum.domain.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * PWA Web Push 단말 구독 해제({@code DELETE /api/v1/notifications/subscriptions}) 요청 본문을 담는다
 * (API_SPEC.md 10.2절). 비활성화할 대상 브라우저 단말의 Push {@code endpoint}를 지정한다.
 */
public record PushSubscriptionDeleteRequest(
		@NotBlank(message = "Push endpoint는 필수입니다.")
		@Size(max = 1000, message = "Push endpoint는 1000자를 초과할 수 없습니다.")
		String endpoint
) {
}
