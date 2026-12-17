package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * 이메일 로그인({@code POST /api/v1/auth/login}) 요청 본문을 전달한다 (API_SPEC.md 4.2절).
 *
 * <p>전달한 이메일은 서비스 계층에서 앞뒤 공백 제거와 소문자 정규화를 거친 뒤
 * {@code LOCAL} 계정의 비밀번호 해시 검증에 사용한다.
 */
public record LoginRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		String email,

		@NotBlank(message = "비밀번호는 필수입니다.")
		String password
) {
}
