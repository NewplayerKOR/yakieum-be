package com.yakieum.global.security;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * 인증 응답의 {@code Set-Cookie} 헤더에 담길 {@code HttpOnly} {@code refresh_token} 쿠키의
 * 생성과 즉시 만료를 담당한다.
 * JavaScript 접근을 막는 {@code HttpOnly}, CSRF를 완화하는 {@code SameSite=Lax},
 * 일반 API 요청으로의 쿠키 전송을 차단하는 경로 제한({@value #REFRESH_TOKEN_COOKIE_PATH})을 일관되게 적용한다.
 */
@Component
@RequiredArgsConstructor
public class RefreshTokenCookieProvider {

	public static final String REFRESH_TOKEN_COOKIE_NAME = "refresh_token";
	public static final String REFRESH_TOKEN_COOKIE_PATH = "/api/v1/auth";
	public static final String SAME_SITE_LAX = "Lax";

	private final JwtProperties jwtProperties;

	/**
	 * Refresh Token 값을 담은 {@code HttpOnly} {@link ResponseCookie}를 생성한다.
	 * {@code Secure} 속성은 {@link JwtProperties#cookieSecure()} 설정을 따른다(운영 {@code true}, 로컬/테스트 {@code false}).
	 *
	 * @param refreshToken 발급된 Refresh Token 문자열
	 * @return Refresh Token 만료 시간과 동일한 {@code Max-Age}를 가진 쿠키 객체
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
	 * 로그아웃·회원탈퇴 시 브라우저에 저장된 {@code refresh_token} 쿠키를 즉시 삭제({@code Max-Age=0})하는 쿠키를 생성한다.
	 * 브라우저가 기존 쿠키를 정확히 덮어쓰도록 발급 시와 동일한 {@code Path}, {@code HttpOnly}, {@code Secure}, {@code SameSite} 속성을 유지한다.
	 *
	 * @return 값이 비어 있고 즉시 만료되는 삭제용 {@link ResponseCookie}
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
