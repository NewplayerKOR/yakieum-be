package com.yakieum.domain.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 이메일 기반 비밀번호 재설정 토큰 TTL 및 메일 발송 어댑터 프로퍼티 (SRS.md 5.14, 5.19절).
 */
@ConfigurationProperties(prefix = "yakieum.password-reset")
public record PasswordResetProperties(
		Boolean mailEnabled,
		long tokenTtlMinutes,
		String resetUrlBase,
		String mailFrom,
		String mailFromName
) {

	public static final String DEFAULT_RESET_URL_BASE = "http://localhost:5173/reset-password";
	public static final String DEFAULT_MAIL_FROM = "no-reply@yakieum.com";
	public static final String DEFAULT_MAIL_FROM_NAME = "약이음";

	public boolean isMailEnabled() {
		return Boolean.TRUE.equals(mailEnabled);
	}

	public long resolvedTokenTtlMinutes() {
		return tokenTtlMinutes > 0 ? tokenTtlMinutes : 15L;
	}

	public String resolvedResetUrlBase() {
		return (resetUrlBase != null && !resetUrlBase.isBlank())
				? resetUrlBase.trim()
				: DEFAULT_RESET_URL_BASE;
	}

	public String resolvedMailFrom() {
		return (mailFrom != null && !mailFrom.isBlank())
				? mailFrom.trim()
				: DEFAULT_MAIL_FROM;
	}

	public String resolvedMailFromName() {
		return (mailFromName != null && !mailFromName.isBlank())
				? mailFromName.trim()
				: DEFAULT_MAIL_FROM_NAME;
	}
}
