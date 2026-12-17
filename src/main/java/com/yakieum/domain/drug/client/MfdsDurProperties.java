package com.yakieum.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 식품의약품안전처 '의약품안전사용서비스(DUR)품목정보({@code DURPrdlstInfoService03})' OpenAPI 연동 설정
 * ({@code mfds.dur.*})을 바인딩하는 프로퍼티 레코드이다.
 * HTTP 연결·읽기 타임아웃(밀리초)과 로컬 캐시 유지 기간({@code cacheTtlHours}, 시간 단위)을 함께 관리한다.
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
