package com.yakieum.global.security;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Redis {@code user:token-valid-after:{userId}} 기준 시각을 관리해
 * 비밀번호 변경·로그아웃·회원탈퇴 직후 기존 Stateless Access Token을 즉시 무효화한다.
 * 인증 서비스가 무효화 기준 시각을 기록하고, {@link JwtAuthenticationFilter}가 매 요청마다
 * 토큰의 발급 시각과 대조해 만료 전 토큰의 재사용을 차단한다.
 *
 * <p>Redis 조회 장애 시 정책은 {@link TokenRevocationProperties#isFailOpen()}을 따른다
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
	 * 현재 시점 이전 및 동일 밀리초에 발급된 해당 회원의 모든 Access Token을 즉시 무효화한다.
	 * 단조 증가 epoch millis를 Redis에 저장하며, Redis 쓰기 실패 시 호출 흐름을 중단하지 않고 오류 로그를 남긴다.
	 *
	 * @param userId 기존 Access Token을 무효화할 회원 ID (null이면 아무 작업도 수행하지 않는다)
	 */
	public void revokeAccessTokensBeforeNow(Long userId) {
		if (userId == null) {
			return;
		}
		long revokedAtEpochMillis = jwtTokenProvider.nextTokenTimestampMillis();
		// 무효화 시점 이전 발급 토큰은 Access Token 수명이 지나면 자연 만료되므로 TTL을 accessExpirationMs(최소 1초)로 제한한다.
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
	 * Access Token의 발급 시각이 Redis에 기록된 회원 무효화 기준 시각 이하인지 판별한다.
	 * Redis 장애 발생 시 {@link TokenRevocationProperties#isFailOpen()}에 따라
	 * Fail-Open({@code false} 반환) 또는 Fail-Closed({@code true} 반환)로 동작한다.
	 *
	 * @param userId                   검증 대상 회원 ID (null이면 {@code false} 반환)
	 * @param tokenIssuedAtEpochMillis 검증할 Access Token의 발급 시각 (epoch millis)
	 * @return 무효화된 토큰이면 {@code true}, 유효하면 {@code false}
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
			// 경계 밀리초에 발급된 기존 토큰까지 확실히 차단하기 위해 이하(<=)로 비교한다.
			return tokenIssuedAtEpochMillis <= validAfterEpochMillis;
		} catch (NumberFormatException e) {
			// 손상된 Redis 값이 정상 인증을 영구 차단하지 않도록 경고 후 무효화 미적용으로 처리한다.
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

	/**
	 * 회원별 Access Token 무효화 타임스탬프를 저장하는 Redis 키 문자열을 생성한다.
	 */
	public static String buildKey(Long userId) {
		return KEY_PREFIX + userId;
	}
}
