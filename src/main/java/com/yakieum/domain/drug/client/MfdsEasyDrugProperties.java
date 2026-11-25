package com.yakieum.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식품의약품안전처 'e약은요(의약품개요정보)' 공공데이터 OpenAPI 연동 설정 프로퍼티.
 */
@ConfigurationProperties(prefix = "mfds.easy-drug")
public record MfdsEasyDrugProperties(
		String baseUrl,
		String serviceKey,
		int connectTimeoutMs,
		int readTimeoutMs,
		long cacheTtlHours
) {
}
