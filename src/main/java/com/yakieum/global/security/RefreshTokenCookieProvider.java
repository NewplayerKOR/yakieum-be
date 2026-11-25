package com.yakieum.global.security;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * API_SPEC.md 1.1절 규격에 따라 HttpOnly refresh_token 쿠키 생성 및 폐기를 담당하는 컴포넌트.
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenCookieProvider {

	public static final String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";
	public static final String REFRESH_TOKEN_COOKIE_PATH = "/api/v1/auth";
	public static final String SAME_SITE_LAX = "Lax";

	private final JwtProperties jwtProperties;

	/**
	 * Refresh Token 값을 담은 HttpOnly ResponseCookie를 생성한다.
	 */
	public ResponseCookie createCookie(String refreshToken) {
		return ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, refreshToken)
				.httpOnly(true)
				.secure(jwtProperties.cookieSecure())
				.path(REFRESH_TOKEN_COOKIE_PATH)
				.maxAge(Duration.ofMillis(jwtProperties.refreshExpirationMs()))
				.sameSite(SAME_SITE_LAX)
				.build();
	}

	/**
	 * 로그아웃 시 브라우저의 refresh_token 쿠키를 즉시 만료(Max-Age=0)시키는 ResponseCookie를 생성한다.
	 */
	public ResponseCookie createExpiredCookie() {
		return ResponseCookie.from(REFRESH_TOKEN_COOKIE_NAME, "")
				.httpOnly(true)
				.secure(jwtProperties.cookieSecure())
				.path(REFRESH_TOKEN_COOKIE_PATH)
				.maxAge(Duration.ZERO)
				.sameSite(SAME_SITE_LAX)
				.build();
	}
}
