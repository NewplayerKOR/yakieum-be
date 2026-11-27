package com.yakieum.domain.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 정책 및 메일 발송 프로퍼티 (SRS.md 5.20절).
 */
@ConfigurationProperties(prefix = "yakieum.email-verification")
public record SignupEmailVerificationProperties(
		Boolean required,
		Boolean mailEnabled,
		long codeTtlSeconds,
		long tokenTtlSeconds,
		long resendCooldownSeconds,
		int maxVerifyAttempts,
		int dailySendLimit,
		String mailFrom,
		String mailFromName
) {

	public static final long DEFAULT_CODE_TTL_SECONDS = 300L;
	public static final long DEFAULT_TOKEN_TTL_SECONDS = 900L;
	public static final long DEFAULT_RESEND_COOLDOWN_SECONDS = 60L;
	public static final int DEFAULT_MAX_VERIFY_ATTEMPTS = 5;
	public static final int DEFAULT_DAILY_SEND_LIMIT = 10;
	public static final String DEFAULT_MAIL_FROM = "no-reply@yakieum.com";
	public static final String DEFAULT_MAIL_FROM_NAME = "약이음";

	public boolean isRequired() {
		return Boolean.TRUE.equals(required);
	}

	public boolean isMailEnabled() {
		return Boolean.TRUE.equals(mailEnabled);
	}

	public long resolvedCodeTtlSeconds() {
		return codeTtlSeconds > 0L ? codeTtlSeconds : DEFAULT_CODE_TTL_SECONDS;
	}

	public long resolvedTokenTtlSeconds() {
		return tokenTtlSeconds > 0L ? tokenTtlSeconds : DEFAULT_TOKEN_TTL_SECONDS;
	}

	public long resolvedResendCooldownSeconds() {
		return resendCooldownSeconds > 0L ? resendCooldownSeconds : DEFAULT_RESEND_COOLDOWN_SECONDS;
	}

	public int resolvedMaxVerifyAttempts() {
		return maxVerifyAttempts > 0 ? maxVerifyAttempts : DEFAULT_MAX_VERIFY_ATTEMPTS;
	}

	public int resolvedDailySendLimit() {
		return dailySendLimit > 0 ? dailySendLimit : DEFAULT_DAILY_SEND_LIMIT;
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
