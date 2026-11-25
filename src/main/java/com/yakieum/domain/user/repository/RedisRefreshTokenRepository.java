package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis(StringRedisTemplate)를 사용하여 회원별 Refresh Token을 관리하는 저장소 구현체.
 */
@Repository
@RequiredArgsConstructor
public class RedisRefreshTokenRepository implements RefreshTokenRepository {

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
