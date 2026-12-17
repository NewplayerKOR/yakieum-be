package com.yakieum.domain.user.dto;

/**
 * 이메일 회원가입({@code POST /api/v1/auth/signup})과 로그인({@code POST /api/v1/auth/login})
 * 성공 응답 본문을 담는다 (API_SPEC.md 4.1, 4.2절).
 *
 * <p>Access Token과 회원·기본 프로필 정보만 응답 본문으로 전달하며, Refresh Token은
 * 컨트롤러가 별도의 {@code HttpOnly} 쿠키({@code Set-Cookie})로 내려준다.
 */
public record AuthTokenResponse(
		Long userId,
		String email,
		String name,
		// 가입 또는 로그인 시 보장하는 회원의 기본 본인(SELF) 프로필 식별자이다.
		Long defaultProfileId,
		String accessToken,
		// Access Token 만료 시간이며 단위는 초(second)이다.
		long accessTokenExpiresIn
) {
}
