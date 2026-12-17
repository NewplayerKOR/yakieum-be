package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 토큰 서명·만료 시간 및 Refresh Token 쿠키 보안 속성을 바인딩한다.
 * {@link JwtTokenProvider}, {@link RefreshTokenCookieProvider}, {@link TokenRevocationService}가 공유한다.
 *
 * @param secret              HMAC-SHA256 서명용 비밀키 (최소 32바이트 이상 필수)
 * @param accessExpirationMs  Access Token 만료 시간 (밀리초, local 기본 3,600,000ms = 1시간, prod 기본 1,800,000ms = 30분)
 * @param refreshExpirationMs Refresh Token 만료 시간 (밀리초, 기본 1,209,600,000ms = 14일)
 * @param cookieSecure        {@code refresh_token} 쿠키의 Secure 속성 여부 (prod {@code true}, local/test {@code false})
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(
		String secret,
		long accessExpirationMs,
		long refreshExpirationMs,
		boolean cookieSecure
) {
}
