package com.phillog.domain.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * PWA Web Push 구독 해제 요청 DTO.
 */
public record PushSubscriptionDeleteRequest(
		@NotBlank(message = "Push endpoint는 필수입니다.")
		@Size(max = 1000, message = "Push endpoint는 1000자를 초과할 수 없습니다.")
		String endpoint
) {
}
