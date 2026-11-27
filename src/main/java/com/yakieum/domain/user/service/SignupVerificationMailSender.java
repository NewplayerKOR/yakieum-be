package com.yakieum.domain.user.service;

/**
 * 이메일 회원가입 6자리 인증코드(OTP) 메일 발송 추상화 인터페이스 (SRS.md 5.20절).
 */
public interface SignupVerificationMailSender {

	/**
	 * 회원가입 6자리 이메일 인증코드 안내 메일을 발송한다.
	 */
	void sendVerificationCodeMail(String toEmail, String verificationCode, long ttlSeconds);
}
