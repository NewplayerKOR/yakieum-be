package com.yakieum.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식품의약품안전처 '의약품 제품 허가정보(DrugPrdtPrmsnInfoService08)' 공공데이터 OpenAPI 연동 설정 프로퍼티.
 */
@ConfigurationProperties(prefix = "mfds.permit")
public record MfdsPermitProperties(
		String baseUrl,
		String serviceKey,
		int connectTimeoutMs,
		int readTimeoutMs,
		long cacheTtlHours
) {
}
