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
		int ttlSeconds
) {
	public WebPushProperties {
		if (subject == null || subject.isBlank()) {
			subject = "mailto:admin@phillog.com";
		}
		if (ttlSeconds <= 0) {
			ttlSeconds = 3600;
		}
	}
}
