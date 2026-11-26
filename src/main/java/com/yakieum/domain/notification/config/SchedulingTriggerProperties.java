package com.yakieum.domain.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 서버리스 알림 스케줄러 HTTP 트리거 인증 시크릿 및 Upstash Redis Smart Gate 설정 프로퍼티.
 */
@ConfigurationProperties(prefix = "yakieum.scheduling")
public record SchedulingTriggerProperties(
		String triggerSecret,
		Boolean dueCacheEnabled
) {

	/**
	 * 내부 스케줄러 트리거 시크릿이 비어 있지 않게 설정되었는지 반환한다.
	 */
	public boolean hasTriggerSecret() {
		return triggerSecret != null && !triggerSecret.isBlank();
	}

	/**
	 * Redis Smart Gate 유휴 스킵 캐시 활성화 여부를 반환한다 (기본값 true).
	 */
	public boolean isDueCacheEnabled() {
		return dueCacheEnabled == null || dueCacheEnabled;
	}
}
