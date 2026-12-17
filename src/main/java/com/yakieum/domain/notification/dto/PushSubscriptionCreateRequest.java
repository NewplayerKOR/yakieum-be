package com.yakieum.domain.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * PWA Web Push 단말 구독 등록({@code POST /api/v1/notifications/subscriptions}) 요청 본문을 담는다
 * (API_SPEC.md 10.1절).
 *
 * <p>브라우저 Push API에서 발급받은 단말 {@code endpoint}와 RFC 8291 페이로드 암호화 키쌍을 전달한다.
 */
public record PushSubscriptionCreateRequest(
		@NotBlank(message = "Push endpoint는 필수입니다.")
		@Size(max = 1000, message = "Push endpoint는 1000자를 초과할 수 없습니다.")
		String endpoint,

		// 브라우저가 생성한 ECDH P-256 공개키(Base64URL 인코딩)이다.
		@NotBlank(message = "p256dh 키는 필수입니다.")
		@Size(max = 500, message = "p256dh 키는 500자를 초과할 수 없습니다.")
		String p256dh,

		// 브라우저가 생성한 페이로드 암호화 인증 시크릿(Base64URL 인코딩)이다.
		@NotBlank(message = "auth 키는 필수입니다.")
		@Size(max = 500, message = "auth 키는 500자를 초과할 수 없습니다.")
		String auth,

		@Size(max = 500, message = "userAgent는 500자를 초과할 수 없습니다.")
		String userAgent
) {
}
