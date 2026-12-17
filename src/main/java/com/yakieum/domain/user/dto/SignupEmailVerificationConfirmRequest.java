package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 이메일 회원가입 6자리 인증코드 확인({@code POST /api/v1/auth/signup/email-verification/confirm})
 * 요청 본문을 전달한다 (API_SPEC.md 4.1.2절).
 *
 * <p>사전 발송 요청으로 수신한 6자리 숫자를 검증해 회원가입용 1회용 인증 토큰을 발급받는 단계에서 사용한다.
 */
public record SignupEmailVerificationConfirmRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email,

		@NotBlank(message = "인증코드는 필수입니다.")
		@Pattern(regexp = "^[0-9]{6}$", message = "인증코드는 6자리 숫자여야 합니다.")
		String code
) {
}
