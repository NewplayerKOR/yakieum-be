package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 이메일 회원가입 6자리 인증코드 발송 요청 DTO (API_SPEC.md 4.1.1절).
 */
public record SignupEmailVerificationRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email
) {
}
