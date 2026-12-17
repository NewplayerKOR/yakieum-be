package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis({@code auth:password-reset:{token}}) 기반 1회용 비밀번호 재설정 토큰 저장소 구현체다.
 * 토큰을 키, 대상 회원 ID 문자열을 값으로 저장하며 TTL 만료 시 자동 소멸한다.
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

	/**
	 * Redis {@code GETDEL} 명령으로 회원 ID를 조회하는 동시에 키를 삭제해 1회용 소비의 원자성을 보장한다.
	 * 동일 토큰으로 동시 요청이 유입되어도 최초 1건만 회원 ID를 획득하며, 손상된 숫자 값은 무효 토큰으로 간주한다.
	 */
	@Override
	public Optional<Long> consumeUserId(String token) {
		if (token == null || token.isBlank()) {
			return Optional.empty();
		}
		String key = buildKey(token);
		// GET과 DEL을 분리하면 동시 요청 시 토큰이 중복 소비될 수 있으므로 단일 원자 명령 GETDEL을 사용한다.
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

	/**
	 * 비밀번호 재설정 토큰에 키 접두사를 결합해 Redis 저장 키를 생성한다.
	 */
	public static String buildKey(String token) {
		return KEY_PREFIX + token;
	}
}
