package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 핵심 인증·의약품 검색·테스트 알림·프로필 이미지 업로드 엔드포인트 대상 Redis 기반 Rate Limiting 정책 프로퍼티.
 */
@ConfigurationProperties(prefix = "yakieum.rate-limit")
public record RateLimitProperties(
		Boolean enabled,
		int loginMaxRequests,
		long loginWindowSeconds,
		int signupMaxRequests,
		long signupWindowSeconds,
		int drugSearchMaxRequests,
		long drugSearchWindowSeconds,
		int passwordResetMaxRequests,
		long passwordResetWindowSeconds,
		int notificationTestMaxRequests,
		long notificationTestWindowSeconds,
		int profileImageMaxRequests,
		long profileImageWindowSeconds,
		int emailVerificationRequestMaxRequests,
		long emailVerificationRequestWindowSeconds,
		int emailVerificationConfirmMaxRequests,
		long emailVerificationConfirmWindowSeconds
) {

	public boolean isEnabled() {
		return enabled == null || enabled;
	}

	public int resolvedLoginMaxRequests() {
		return loginMaxRequests > 0 ? loginMaxRequests : 20;
	}

	public long resolvedLoginWindowSeconds() {
		return loginWindowSeconds > 0 ? loginWindowSeconds : 60L;
	}

	public int resolvedSignupMaxRequests() {
		return signupMaxRequests > 0 ? signupMaxRequests : 10;
	}

	public long resolvedSignupWindowSeconds() {
		return signupWindowSeconds > 0 ? signupWindowSeconds : 60L;
	}

	public int resolvedDrugSearchMaxRequests() {
		return drugSearchMaxRequests > 0 ? drugSearchMaxRequests : 30;
	}

	public long resolvedDrugSearchWindowSeconds() {
		return drugSearchWindowSeconds > 0 ? drugSearchWindowSeconds : 60L;
	}

	public int resolvedPasswordResetMaxRequests() {
		return passwordResetMaxRequests > 0 ? passwordResetMaxRequests : 5;
	}

	public long resolvedPasswordResetWindowSeconds() {
		return passwordResetWindowSeconds > 0 ? passwordResetWindowSeconds : 60L;
	}

	public int resolvedNotificationTestMaxRequests() {
		return notificationTestMaxRequests > 0 ? notificationTestMaxRequests : 5;
	}

	public long resolvedNotificationTestWindowSeconds() {
		return notificationTestWindowSeconds > 0 ? notificationTestWindowSeconds : 60L;
	}

	public int resolvedProfileImageMaxRequests() {
		return profileImageMaxRequests > 0 ? profileImageMaxRequests : 10;
	}

	public long resolvedProfileImageWindowSeconds() {
		return profileImageWindowSeconds > 0 ? profileImageWindowSeconds : 60L;
	}

	public int resolvedEmailVerificationRequestMaxRequests() {
		return emailVerificationRequestMaxRequests > 0 ? emailVerificationRequestMaxRequests : 5;
	}

	public long resolvedEmailVerificationRequestWindowSeconds() {
		return emailVerificationRequestWindowSeconds > 0 ? emailVerificationRequestWindowSeconds : 60L;
	}

	public int resolvedEmailVerificationConfirmMaxRequests() {
		return emailVerificationConfirmMaxRequests > 0 ? emailVerificationConfirmMaxRequests : 10;
	}

	public long resolvedEmailVerificationConfirmWindowSeconds() {
		return emailVerificationConfirmWindowSeconds > 0 ? emailVerificationConfirmWindowSeconds : 60L;
	}
}
