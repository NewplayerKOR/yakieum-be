package com.yakieum.domain.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 이메일 기반 비밀번호 재설정 토큰 TTL 및 메일 발송 어댑터 프로퍼티 (SRS.md 5.14절).
 */
@ConfigurationProperties(prefix = "yakieum.password-reset")
public record PasswordResetProperties(
		Boolean mailEnabled,
		long tokenTtlMinutes,
		String resetUrlBase,
		String mailFrom
) {

	public boolean isMailEnabled() {
		return Boolean.TRUE.equals(mailEnabled);
	}

	public long resolvedTokenTtlMinutes() {
		return tokenTtlMinutes > 0 ? tokenTtlMinutes : 15L;
	}

	public String resolvedResetUrlBase() {
		return (resetUrlBase != null && !resetUrlBase.isBlank())
				? resetUrlBase.trim()
				: "http://localhost:3000/auth/password-reset";
	}

	public String resolvedMailFrom() {
		return (mailFrom != null && !mailFrom.isBlank())
				? mailFrom.trim()
				: "no-reply@yakieum.com";
	}
}
