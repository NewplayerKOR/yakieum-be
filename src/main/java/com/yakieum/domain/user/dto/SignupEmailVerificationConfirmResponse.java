package com.yakieum.domain.user.dto;

/**
 * 이메일 회원가입 6자리 인증코드 확인({@code POST /api/v1/auth/signup/email-verification/confirm})
 * 성공 응답 본문을 담는다 (API_SPEC.md 4.1.2절).
 *
 * <p>발급한 1회용 {@code verificationToken}은 유효 시간 내에 회원가입 요청
 * ({@code POST /api/v1/auth/signup})의 {@code emailVerificationToken}으로 전달해 소비한다.
 */
public record SignupEmailVerificationConfirmResponse(
		String email,
		// 회원가입 요청의 emailVerificationToken 필드에 전달하는 1회용 이메일 선인증 토큰이다.
		String verificationToken,
		// verificationToken의 유효 시간이며 단위는 초(second)이다.
		long expiresInSeconds
) {
}
