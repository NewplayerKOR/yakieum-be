package com.yakieum.domain.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * PWA Web Push 구독 등록 요청 DTO.
 */
public record PushSubscriptionCreateRequest(
		@NotBlank(message = "Push endpoint는 필수입니다.")
		@Size(max = 1000, message = "Push endpoint는 1000자를 초과할 수 없습니다.")
		String endpoint,

		@NotBlank(message = "p256dh 키는 필수입니다.")
		@Size(max = 500, message = "p256dh 키는 500자를 초과할 수 없습니다.")
		String p256dh,

		@NotBlank(message = "auth 키는 필수입니다.")
		@Size(max = 500, message = "auth 키는 500자를 초과할 수 없습니다.")
		String auth,

		@Size(max = 500, message = "userAgent는 500자를 초과할 수 없습니다.")
		String userAgent
) {
}
