package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis 기반 Access Token 즉시 무효화(user:token-valid-after:{userId}) 장애 정책 설정 프로퍼티.
 *
 * @param failOpen Redis 장애 시 true이면 JWT 서명·만료가 유효한 요청을 허용(가용성 우선), false이면 401 차단(보안 우선)
 */
@ConfigurationProperties(prefix = "phillog.security.token-revocation")
public record TokenRevocationProperties(
		Boolean failOpen
) {

	public boolean isFailOpen() {
		return failOpen == null || failOpen;
	}
}
