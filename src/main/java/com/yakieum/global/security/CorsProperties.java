package com.yakieum.global.security;

import java.util.List;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 환경변수({@code CORS_ALLOWED_ORIGINS}) 기반 CORS 허용 출처 및 프리플라이트 캐시 설정을 바인딩한다.
 * {@code SecurityConfig#corsConfigurationSource}가 이 프로퍼티를 읽어 전역 CORS 정책을 등록한다.
 *
 * @param allowedOrigins 브라우저 요청을 허용할 출처 목록 (미설정 시 로컬 개발 출처 폴백)
 * @param maxAgeSeconds  브라우저 프리플라이트 응답 캐시 유효 시간 (초, 0 이하 시 기본 3600초)
 */
@ConfigurationProperties(prefix = "yakieum.cors")
public record CorsProperties(
		List<String> allowedOrigins,
		long maxAgeSeconds
) {

	private static final String DEFAULT_LOCAL_ORIGIN = "http://localhost:3000";
	private static final long DEFAULT_MAX_AGE_SECONDS = 3600L;

	/**
	 * null 및 공백 항목을 정제한 허용 출처 목록을 반환한다.
	 * 유효한 출처가 하나도 없으면 로컬 프론트엔드 기본값({@code http://localhost:3000})을 반환한다.
	 *
	 * @return 비어 있지 않은 허용 Origin 목록
	 */
	public List<String> resolvedAllowedOrigins() {
		if (allowedOrigins == null || allowedOrigins.isEmpty()) {
			return List.of(DEFAULT_LOCAL_ORIGIN);
		}
		List<String> sanitized = allowedOrigins.stream()
				.filter(Objects::nonNull)
				.map(String::trim)
				.filter(origin -> !origin.isBlank())
				.toList();
		return sanitized.isEmpty() ? List.of(DEFAULT_LOCAL_ORIGIN) : sanitized;
	}

	/**
	 * 양수로 설정된 프리플라이트 캐시 시간을 반환하며, 미설정 또는 0 이하이면 기본 3600초를 반환한다.
	 *
	 * @return Access-Control-Max-Age 값 (초 단위)
	 */
	public long resolvedMaxAgeSeconds() {
		return maxAgeSeconds > 0 ? maxAgeSeconds : DEFAULT_MAX_AGE_SECONDS;
	}
}
