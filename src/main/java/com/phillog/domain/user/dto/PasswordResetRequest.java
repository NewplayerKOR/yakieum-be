package com.phillog.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * 이메일 비밀번호 재설정 요청 DTO (API_SPEC.md 14.2절).
 */
public record PasswordResetRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		String email
) {
}
