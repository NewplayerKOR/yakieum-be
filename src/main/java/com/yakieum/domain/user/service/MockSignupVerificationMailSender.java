package com.yakieum.domain.user.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 및 SMTP 미설정 환경에서 실제 메일 서버 호출 없이 마스킹된 요약 로그로 발송을 대체하는 Mock Sender.
 */
@Slf4j
@Component
@ConditionalOnProperty(
		prefix = "yakieum.email-verification",
		name = "mail-enabled",
		havingValue = "false",
		matchIfMissing = true
)
public class MockSignupVerificationMailSender implements SignupVerificationMailSender {

	@Override
	public void sendVerificationCodeMail(String toEmail, String verificationCode, long ttlSeconds) {
		log.info(
				"[MockSignupVerificationMail] to={} ttlSeconds={} codeLength={}",
				maskEmail(toEmail),
				ttlSeconds,
				verificationCode == null ? 0 : verificationCode.length()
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
