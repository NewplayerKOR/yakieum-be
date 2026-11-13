package com.phillog.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식품의약품안전처 '의약품안전사용서비스(DUR)품목정보(DURPrdlstInfoService03)' 공공데이터 OpenAPI 연동 설정 프로퍼티.
 */
@ConfigurationProperties(prefix = "mfds.dur")
public record MfdsDurProperties(
		String baseUrl,
		String serviceKey,
		int connectTimeoutMs,
		int readTimeoutMs,
		long cacheTtlHours
) {
}
