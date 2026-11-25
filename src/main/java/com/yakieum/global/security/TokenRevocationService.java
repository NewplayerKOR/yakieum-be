package com.yakieum.global.security;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Redis {@code user:token-valid-after:{userId}} 타임스탬프를 관리하여
 * 비밀번호 변경·로그아웃·회원탈퇴 직후 기존 Access Token을 즉시 무효화하는 서비스.
 *
 * <p>Redis 장애 시 정책은 {@link TokenRevocationProperties#isFailOpen()}을 따른다
 * (기본값 {@code true}: 가용성 우선 Fail-Open, {@code false}: 보안 우선 Fail-Closed).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

	public static final String KEY_PREFIX = "user:token-valid-after:";

	private final StringRedisTemplate stringRedisTemplate;
	private final JwtProperties jwtProperties;
	private final JwtTokenProvider jwtTokenProvider;
	private final TokenRevocationProperties tokenRevocationProperties;

	/**
	 * 현재 시점(단조 증가 epoch millis) 이전·동일 시각에 발급된 해당 회원의 모든 Access Token을 즉시 무효화한다.
	 */
	public void revokeAccessTokensBeforeNow(Long userId) {
		if (userId == null) {
			return;
		}
		long revokedAtEpochMillis = jwtTokenProvider.nextTokenTimestampMillis();
		Duration ttl = Duration.ofMillis(Math.max(1_000L, jwtProperties.accessExpirationMs()));
		try {
			stringRedisTemplate.opsForValue().set(
					buildKey(userId),
					String.valueOf(revokedAtEpochMillis),
					ttl
			);
		} catch (RuntimeException e) {
			log.error("Redis Access Token 무효화 타임스탬프 저장에 실패했습니다(userId={}): {}",
					userId, e.getMessage());
		}
	}

	/**
	 * 해당 Access Token의 발급 시각(epoch millis)이 회원의 무효화 기준 시각 이하인지 판별한다.
	 */
	public boolean isAccessTokenRevoked(Long userId, long tokenIssuedAtEpochMillis) {
		if (userId == null) {
			return false;
		}
		try {
			String rawValidAfter = stringRedisTemplate.opsForValue().get(buildKey(userId));
			if (rawValidAfter == null || rawValidAfter.isBlank()) {
				return false;
			}
			long validAfterEpochMillis = Long.parseLong(rawValidAfter.trim());
			return tokenIssuedAtEpochMillis <= validAfterEpochMillis;
		} catch (NumberFormatException e) {
			log.warn("Redis Access Token 무효화 타임스탬프 형식이 올바르지 않습니다(userId={}): {}",
					userId, e.getMessage());
			return false;
		} catch (RuntimeException e) {
			boolean failOpen = tokenRevocationProperties.isFailOpen();
			log.warn("Redis Access Token 무효화 조회에 실패해 {} 정책을 적용합니다(userId={}): {}",
					failOpen ? "Fail-Open(허용)" : "Fail-Closed(차단)",
					userId,
					e.getMessage());
			return !failOpen;
		}
	}

	public static String buildKey(Long userId) {
		return KEY_PREFIX + userId;
	}
}
