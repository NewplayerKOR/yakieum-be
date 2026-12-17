package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 이메일 회원가입 6자리 인증코드 발송({@code POST /api/v1/auth/signup/email-verification/request})
 * 요청 본문을 전달한다 (API_SPEC.md 4.1.1절).
 *
 * <p>회원가입 전 이메일 소유권 확인 흐름의 시작점으로, 미가입 이메일을 정규화한 뒤
 * 쿨다운과 일일 발송 상한을 검사해 인증코드 메일을 발송하는 데 사용한다.
 */
public record SignupEmailVerificationRequest(
		@NotBlank(message = "이메일은 필수입니다.")
		@Email(message = "올바른 이메일 형식이 아닙니다.")
		@Size(max = 255, message = "이메일은 255자 이하여야 합니다.")
		String email
) {
}
