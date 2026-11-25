package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 이메일 비밀번호 재설정 확정 요청 DTO (API_SPEC.md 14.3절).
 */
public record PasswordResetConfirmRequest(
		@NotBlank(message = "비밀번호 재설정 토큰은 필수입니다.")
		String token,

		@NotBlank(message = "새 비밀번호는 필수입니다.")
		@Size(min = 8, max = 100, message = "새 비밀번호는 8자 이상 100자 이하로 입력해야 합니다.")
		String newPassword
) {
}
