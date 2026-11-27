package com.yakieum.domain.user.dto;

/**
 * 이메일 회원가입 6자리 인증코드 발송 응답 DTO (API_SPEC.md 4.1.1절).
 */
public record SignupEmailVerificationRequestResponse(
		String email,
		long expiresInSeconds,
		long resendCooldownSeconds
) {
}
