package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis 기반 Access Token 즉시 무효화({@code user:token-valid-after:{userId}}) 조회 중
 * Redis 장애가 발생했을 때의 폴백 정책을 바인딩한다.
 * {@link TokenRevocationService}가 참조하며, 미설정 시 가용성을 우선해 {@code true}(Fail-Open)를 기본 적용한다.
 *
 * @param failOpen Redis 장애 시 {@code true}이면 JWT 서명·만료가 유효한 요청을 허용(Fail-Open),
 *                 {@code false}이면 무효화로 간주해 401 차단(Fail-Closed)
 */
@ConfigurationProperties(prefix = "yakieum.security.token-revocation")
public record TokenRevocationProperties(
		Boolean failOpen
) {

	public boolean isFailOpen() {
		return failOpen == null || failOpen;
	}
}
