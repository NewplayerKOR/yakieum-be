package com.yakieum.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식품의약품안전처 'e약은요(의약품개요정보, {@code DrbEasyDrugInfoService})' OpenAPI 연동 설정
 * ({@code mfds.easy-drug.*})을 바인딩하는 프로퍼티 레코드이다.
 * HTTP 연결·읽기 타임아웃(밀리초)과 로컬 캐시 유지 기간({@code cacheTtlHours}, 시간 단위)을 함께 관리한다.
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
