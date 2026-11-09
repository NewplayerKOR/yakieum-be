package com.phillog.domain.user.dto;

import com.phillog.domain.user.entity.AuthProvider;

/**
 * OAuth2 소셜 로그인 성공 시 반환되는 토큰·회원·신규 가입 여부·기본 프로필 응답 DTO (API_SPEC.md 4.3절).
 */
public record OAuth2LoginResponse(
		Long userId,
		String email,
		String name,
		AuthProvider authProvider,
		boolean isNewUser,
		Long defaultProfileId,
		String accessToken,
		long accessTokenExpiresIn
) {
}
