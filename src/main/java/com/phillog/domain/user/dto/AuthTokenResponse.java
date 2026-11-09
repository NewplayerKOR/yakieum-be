package com.phillog.domain.user.dto;

/**
 * 이메일 회원가입 및 로그인 성공 시 반환되는 토큰·회원·기본 프로필 응답 DTO (API_SPEC.md 4.1, 4.2절).
 */
public record AuthTokenResponse(
		Long userId,
		String email,
		String name,
		Long defaultProfileId,
		String accessToken,
		long accessTokenExpiresIn
) {
}
