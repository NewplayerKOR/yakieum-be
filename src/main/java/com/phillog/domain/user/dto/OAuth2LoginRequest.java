package com.phillog.domain.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * OAuth2 소셜 로그인 인가 코드 교환 요청 DTO (API_SPEC.md 4.3절).
 */
public record OAuth2LoginRequest(
		@NotBlank(message = "인가 코드는 필수입니다.")
		String authorizationCode,

		String redirectUri
) {
}
