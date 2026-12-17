package com.yakieum.domain.user.service;

/**
 * 이메일 비밀번호 재설정 안내 메일 발송을 추상화하는 인터페이스다.
 * {@code yakieum.password-reset.mail-enabled} 설정에 따라 SMTP 구현체({@link SmtpPasswordResetMailSender}) 또는
 * 로컬·테스트용 Mock 구현체({@link MockPasswordResetMailSender})가 활성화된다.
 */
public interface PasswordResetMailSender {

	/**
	 * 비밀번호 재설정 1회용 토큰 링크가 포함된 안내 메일을 발송한다.
	 *
	 * @param toEmail    수신자 이메일 주소
	 * @param userName   메일 본문 인사말에 표시할 회원 이름
	 * @param resetToken 재설정 링크 쿼리 파라미터에 포함할 1회용 토큰
	 * @param ttlMinutes 토큰 유효 시간(분)
	 */
	void sendPasswordResetMail(String toEmail, String userName, String resetToken, long ttlMinutes);
}
