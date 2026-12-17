package com.yakieum.domain.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code yakieum.password-reset} 프로퍼티를 바인딩해 비밀번호 재설정 토큰 TTL과 메일 발송 설정을 관리한다.
 * 각 {@code resolved*()} 메서드는 미설정·0 이하·공백 값 입력 시 안전한 기본값으로 폴백해 설정 누락에 의한 오동작을 방지한다.
 *
 * @param mailEnabled     실제 SMTP 메일 발송 활성화 여부({@code false} 또는 미설정 시 Mock 발송기를 사용한다)
 * @param tokenTtlMinutes 1회용 비밀번호 재설정 토큰 유효 시간(분, 기본 15분)
 * @param resetUrlBase    메일 본문에 포함할 프론트엔드 비밀번호 재설정 페이지 기본 URL
 * @param mailFrom        발신자 이메일 주소
 * @param mailFromName    메일 클라이언트에 표시할 발신자 이름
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

	/**
	 * 비밀번호 재설정 토큰 유효 시간(분)을 반환하며 0 이하이면 기본값 15분으로 폴백한다.
	 */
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
