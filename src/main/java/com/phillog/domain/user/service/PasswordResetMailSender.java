package com.phillog.domain.user.service;

/**
 * 이메일 비밀번호 재설정 안내 메일 발송 추상화 인터페이스 (SRS.md 5.14절).
 */
public interface PasswordResetMailSender {

	/**
	 * 비밀번호 재설정 1회용 토큰 안내 메일을 발송한다.
	 */
	void sendPasswordResetMail(String toEmail, String userName, String resetToken, long ttlMinutes);
}
