package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * 이메일 비밀번호 재설정 안내 발송({@code POST /api/v1/auth/password-reset/request}) 요청 본문을 전달한다 (API_SPEC.md 14.2절).
 *
 * <p>계정 열거 공격을 방지하기 위해 미가입 이메일이나 소셜 계정이 들어와도
 * API 계층은 동일한 성공 응답 흐름을 유지한다.
 */
public record PasswordResetRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		String email
) {
}
