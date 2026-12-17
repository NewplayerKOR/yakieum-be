package com.yakieum.domain.user.dto;

/**
 * 이메일 회원가입 6자리 인증코드 발송({@code POST /api/v1/auth/signup/email-verification/request})
 * 성공 응답 본문을 담는다 (API_SPEC.md 4.1.1절).
 *
 * <p>클라이언트가 인증코드 만료 타이머와 재발송 대기 시간을 표시할 수 있도록
 * 초(second) 단위의 유효 시간과 쿨다운 값을 함께 반환한다.
 */
public record SignupEmailVerificationRequestResponse(
		String email,
		// 발송한 6자리 인증코드의 유효 시간이며 단위는 초(second)이다.
		long expiresInSeconds,
		// 동일 이메일에 대한 인증코드 재발송 대기 시간이며 단위는 초(second)이다.
		long resendCooldownSeconds
) {
}
