package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis({@code auth:password-reset:{token}}) 기반 1회용 비밀번호 재설정 토큰 저장소 구현체.
 */
@Repository
@RequiredArgsConstructor
public class RedisPasswordResetTokenRepository implements PasswordResetTokenRepository {

	public static final String KEY_PREFIX = "auth:password-reset:";

	private final StringRedisTemplate redisTemplate;

	@Override
	public void save(String token, Long userId, Duration ttl) {
		redisTemplate.opsForValue().set(buildKey(token), String.valueOf(userId), ttl);
	}

	@Override
	public Optional<Long> consumeUserId(String token) {
		if (token == null || token.isBlank()) {
			return Optional.empty();
		}
		String key = buildKey(token);
		String rawUserId = redisTemplate.opsForValue().getAndDelete(key);
		if (rawUserId == null || rawUserId.isBlank()) {
			return Optional.empty();
		}
		try {
			return Optional.of(Long.parseLong(rawUserId.trim()));
		} catch (NumberFormatException ignored) {
			return Optional.empty();
		}
	}

	@Override
	public void delete(String token) {
		if (token == null || token.isBlank()) {
			return;
		}
		redisTemplate.delete(buildKey(token));
	}

	public static String buildKey(String token) {
		return KEY_PREFIX + token;
	}
}
