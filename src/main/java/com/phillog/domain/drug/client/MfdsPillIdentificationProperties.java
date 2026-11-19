package com.phillog.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식약처 낱알식별정보 OpenAPI(MdcinGrnIdntfcInfoService01) 연동 프로퍼티.
 */
@ConfigurationProperties(prefix = "mfds.pill-identification")
public record MfdsPillIdentificationProperties(
		Boolean enabled,
		String baseUrl,
		String serviceKey,
		int connectTimeoutMs,
		int readTimeoutMs,
		long cacheTtlHours
) {

	public boolean isEnabled() {
		return Boolean.TRUE.equals(enabled);
	}

	public long resolvedCacheTtlHours() {
		return cacheTtlHours > 0 ? cacheTtlHours : 6L;
	}
}
