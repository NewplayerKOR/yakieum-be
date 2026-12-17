package com.yakieum.domain.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code yakieum.email-verification} 프로퍼티를 바인딩해 회원가입 사전 6자리 인증코드(OTP) 정책과 메일 발송 설정을 관리한다.
 * 각 {@code resolved*()} 메서드는 0 이하 수치나 공백 문자열이 주입되어도 {@code DEFAULT_*} 상수로 폴백해
 * 운영 설정 누락으로 보안 제한(TTL·쿨다운·시도 횟수·일일 상한)이 무력화되는 것을 방지한다.
 *
 * @param required              회원가입 시 사전 이메일 인증 필수 여부(로컬 기본 {@code false}, 운영 기본 {@code true})
 * @param mailEnabled           실제 SMTP 메일 발송 활성화 여부({@code false} 또는 미설정 시 Mock 발송기를 사용한다)
 * @param codeTtlSeconds        6자리 OTP 유효 시간(초, 기본 300초)
 * @param tokenTtlSeconds       인증 완료 후 발급하는 1회용 {@code verificationToken} 유효 시간(초, 기본 900초)
 * @param resendCooldownSeconds 동일 이메일 재발송 쿨다운 시간(초, 기본 60초)
 * @param maxVerifyAttempts     OTP 최대 오입력 허용 횟수(기본 5회)
 * @param dailySendLimit        동일 이메일 일일 최대 발송 횟수(기본 10회)
 * @param mailFrom              발신자 이메일 주소
 * @param mailFromName          메일 클라이언트에 표시할 발신자 이름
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

	/**
	 * 회원가입 시 사전 이메일 인증 완료 토큰을 필수로 요구할지 반환한다.
	 */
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
