package com.yakieum.domain.user.service;

/**
 * 이메일 회원가입 6자리 인증코드(OTP) 안내 메일 발송을 추상화하는 인터페이스다.
 * {@code yakieum.email-verification.mail-enabled} 설정에 따라 SMTP 구현체({@link SmtpSignupVerificationMailSender}) 또는
 * 로컬·테스트용 Mock 구현체({@link MockSignupVerificationMailSender})가 활성화된다.
 */
public interface SignupVerificationMailSender {

	/**
	 * 회원가입 6자리 이메일 인증코드 안내 메일을 발송한다.
	 *
	 * @param toEmail          수신자 이메일 주소
	 * @param verificationCode 6자리 숫자 OTP 평문 코드
	 * @param ttlSeconds       인증코드 유효 시간(초)
	 */
	void sendVerificationCodeMail(String toEmail, String verificationCode, long ttlSeconds);
}
