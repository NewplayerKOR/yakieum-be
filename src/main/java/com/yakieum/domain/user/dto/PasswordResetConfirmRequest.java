package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 이메일 비밀번호 재설정 확정({@code POST /api/v1/auth/password-reset/confirm}) 요청 본문을 전달한다 (API_SPEC.md 14.3절).
 *
 * <p>안내 메일로 발급받은 1회용 재설정 토큰과 새 비밀번호를 전달하며, 서비스 계층이 토큰을
 * 원자적으로 소비한 뒤 {@code LOCAL} 계정의 비밀번호를 갱신한다.
 */
public record PasswordResetConfirmRequest(
		@NotBlank(message = "비밀번호 재설정 토큰은 필수입니다.")
		String token,

		@NotBlank(message = "새 비밀번호는 필수입니다.")
		@Size(min = 8, max = 100, message = "새 비밀번호는 8자 이상 100자 이하로 입력해야 합니다.")
		String newPassword
) {
}
