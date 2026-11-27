package com.yakieum.domain.user.dto;

/**
 * 이메일 회원가입 6자리 인증코드 확인 및 1회용 토큰 발급 응답 DTO (API_SPEC.md 4.1.2절).
 */
public record SignupEmailVerificationConfirmResponse(
		String email,
		String verificationToken,
		long expiresInSeconds
) {
}
