package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 카카오·구글 OAuth2 소셜 로그인({@code POST /api/v1/auth/oauth2/{provider}})의
 * 인가 코드 교환 요청 본문을 전달한다 (API_SPEC.md 4.3절).
 */
public record OAuth2LoginRequest(
		@NotBlank(message = "인가 코드는 필수입니다.")
		String authorizationCode,

		// 선택 입력이며, null이거나 공백이면 서버 OAuth2 설정의 기본 redirectUri를 사용한다.
		String redirectUri
) {
}
