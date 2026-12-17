package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * {@code LOCAL} 계정 비밀번호 변경({@code PATCH /api/v1/users/me/password}) 요청 본문을 전달한다 (API_SPEC.md 4.7절).
 *
 * <p>현재 비밀번호 검증 후 새 비밀번호로 갱신하는 데 사용하며, 소셜 로그인 계정 요청은 서비스 계층에서 거부한다.
 */
public record UserPasswordChangeRequest(
		@NotBlank(message = "현재 비밀번호는 필수입니다.")
		String currentPassword,

		@NotBlank(message = "새 비밀번호는 필수입니다.")
		@Size(min = 8, max = 100, message = "새 비밀번호는 8자 이상 100자 이하여야 합니다.")
		String newPassword
) {
}
