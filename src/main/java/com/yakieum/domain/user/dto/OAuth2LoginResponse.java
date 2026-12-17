package com.yakieum.domain.user.dto;

import com.yakieum.domain.user.entity.AuthProvider;

/**
 * OAuth2 소셜 로그인({@code POST /api/v1/auth/oauth2/{provider}}) 성공 응답 본문을 담는다 (API_SPEC.md 4.3절).
 *
 * <p>기존 회원 로그인과 미가입 회원 자동 가입 결과를 공통 형식으로 반환하며,
 * Refresh Token은 응답 본문이 아닌 {@code HttpOnly} 쿠키({@code Set-Cookie})로 전달한다.
 */
public record OAuth2LoginResponse(
		Long userId,
		String email,
		String name,
		AuthProvider authProvider,
		// true이면 이번 소셜 로그인으로 신규 계정과 기본 본인(SELF) 프로필을 자동 생성했음을 나타낸다.
		boolean isNewUser,
		// 회원의 기본 본인(SELF) 프로필 식별자이다.
		Long defaultProfileId,
		String accessToken,
		// Access Token 만료 시간이며 단위는 초(second)이다.
		long accessTokenExpiresIn
) {
}
