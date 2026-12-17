package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis({@code auth:refresh:{userId}})를 사용해 회원별 최신 Refresh Token을 TTL과 함께 관리하는 구현체다.
 * 회원당 단일 키를 덮어쓰는 구조로, 재로그인이나 Refresh Token Rotation 시 마지막 토큰만 유효하게 유지한다.
 */
@Repository
@RequiredArgsConstructor
public class RedisRefreshTokenRepository implements RefreshTokenRepository {

	// 회원별 Refresh Token 저장 키 접두사(최종 키 형식: auth:refresh:{userId})다.
	public static final String KEY_PREFIX = "auth:refresh:";

	private final StringRedisTemplate redisTemplate;

	@Override
	public void save(Long userId, String refreshToken, Duration ttl) {
		redisTemplate.opsForValue().set(buildKey(userId), refreshToken, ttl);
	}

	@Override
	public Optional<String> findByUserId(Long userId) {
		return Optional.ofNullable(redisTemplate.opsForValue().get(buildKey(userId)));
	}

	@Override
	public void deleteByUserId(Long userId) {
		redisTemplate.delete(buildKey(userId));
	}

	private String buildKey(Long userId) {
		return KEY_PREFIX + userId;
	}
}
