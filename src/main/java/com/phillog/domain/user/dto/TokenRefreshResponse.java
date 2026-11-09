package com.phillog.domain.user.dto;

/**
 * 토큰 재발급(POST /api/v1/auth/refresh) 응답 DTO (API_SPEC.md 4.4절).
 */
public record TokenRefreshResponse(
		String accessToken,
		long accessTokenExpiresIn
) {
}
