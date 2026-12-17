package com.yakieum.domain.user.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * {@code yakieum.password-reset.mail-enabled=false}이거나 설정이 누락({@code matchIfMissing = true})된 로컬·테스트 환경용 Mock 발송기다.
 * 외부 SMTP 서버를 호출하지 않고 마스킹된 이메일과 토큰 길이만 요약 로그로 기록하며, 보안상 토큰 원문은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
		prefix = "yakieum.password-reset",
		name = "mail-enabled",
		havingValue = "false",
		matchIfMissing = true
)
public class MockPasswordResetMailSender implements PasswordResetMailSender {

	/**
	 * 실제 메일 발송을 생략하고 마스킹된 수신자·유효 시간·토큰 길이만 정보 로그로 남긴다.
	 */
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
