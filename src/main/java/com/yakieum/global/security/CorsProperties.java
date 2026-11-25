package com.yakieum.global.security;

import java.util.List;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 환경변수(CORS_ALLOWED_ORIGINS) 기반 CORS 허용 출처 및 프리플라이트 캐시 설정 프로퍼티.
 */
@ConfigurationProperties(prefix = "phillog.cors")
public record CorsProperties(
		List<String> allowedOrigins,
		long maxAgeSeconds
) {

	private static final String DEFAULT_LOCAL_ORIGIN = "http://localhost:3000";
	private static final long DEFAULT_MAX_AGE_SECONDS = 3600L;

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

	public long resolvedMaxAgeSeconds() {
		return maxAgeSeconds > 0 ? maxAgeSeconds : DEFAULT_MAX_AGE_SECONDS;
	}
}
