package com.phillog.domain.user.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 및 SMTP 미설정 환경에서 실제 메일 서버 호출 없이 로그로 발송을 대체하는 Mock Sender.
 */
@Slf4j
@Component
@ConditionalOnProperty(
		prefix = "phillog.password-reset",
		name = "mail-enabled",
		havingValue = "false",
		matchIfMissing = true
)
public class MockPasswordResetMailSender implements PasswordResetMailSender {

	@Override
	public void sendPasswordResetMail(String toEmail, String userName, String resetToken, long ttlMinutes) {
		log.info(
				"[MockPasswordResetMail] to={} userName={} ttlMinutes={} tokenLength={}",
				maskEmail(toEmail),
				userName,
				ttlMinutes,
				resetToken == null ? 0 : resetToken.length()
		);
	}

	private String maskEmail(String email) {
		if (email == null || !email.contains("@")) {
			return "***";
		}
		int atIndex = email.indexOf('@');
		if (atIndex <= 2) {
			return "*" + email.substring(atIndex);
		}
		return email.substring(0, 2) + "***" + email.substring(atIndex);
	}
}
