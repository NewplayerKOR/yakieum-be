package com.phillog.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * LOCAL 계정 비밀번호 변경 요청 DTO (API_SPEC.md 4.7절).
 */
public record UserPasswordChangeRequest(
		@NotBlank(message = "현재 비밀번호는 필수입니다.")
		String currentPassword,

		@NotBlank(message = "새 비밀번호는 필수입니다.")
		@Size(min = 8, max = 100, message = "새 비밀번호는 8자 이상 100자 이하여야 합니다.")
		String newPassword
) {
}
