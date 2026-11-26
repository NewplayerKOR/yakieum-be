package com.yakieum.domain.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * PWA Web Push(VAPID) 설정 프로퍼티.
 */
@ConfigurationProperties(prefix = "web-push.vapid")
public record WebPushProperties(
		boolean enabled,
		String publicKey,
		String privateKey,
		String subject,
		int ttlSeconds,
		long awaitDispatchTimeoutMs
) {

	public static final long DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS = 8000L;

	public WebPushProperties {
		if (subject == null || subject.isBlank()) {
			subject = "mailto:admin@yakieum.com";
		}
		if (ttlSeconds <= 0) {
			ttlSeconds = 3600;
		}
		if (awaitDispatchTimeoutMs <= 0L) {
			awaitDispatchTimeoutMs = DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS;
		}
	}
}
