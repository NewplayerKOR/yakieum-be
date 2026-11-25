package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 토큰 발급·검증 및 Refresh Token 쿠키 설정 프로퍼티.
 *
 * @param secret              HMAC-SHA 서명용 비밀키 (최소 32바이트 이상)
 * @param accessExpirationMs  Access Token 만료 시간 (밀리초, 기본 3,600,000ms = 1시간)
 * @param refreshExpirationMs Refresh Token 만료 시간 (밀리초, 기본 1,209,600,000ms = 14일)
 * @param cookieSecure        refresh_token 쿠키의 Secure 속성 여부 (운영 true, 로컬/테스트 false)
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(
		String secret,
		long accessExpirationMs,
		long refreshExpirationMs,
		boolean cookieSecure
) {
}
