package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis 기반 이메일 회원가입 6자리 인증코드(OTP)·쿨다운·일일 발송 상한·1회용 인증 토큰 저장소 구현체 (SRS.md 5.20절).
 */
@Repository
@RequiredArgsConstructor
public class RedisSignupEmailVerificationRepository implements SignupEmailVerificationRepository {

	public static final String COOLDOWN_KEY_PREFIX = "auth:signup-verify:cooldown:";
	public static final String DAILY_KEY_PREFIX = "auth:signup-verify:daily:";
	public static final String CODE_KEY_PREFIX = "auth:signup-verify:code:";
	public static final String TOKEN_KEY_PREFIX = "auth:signup-verify:token:";

	public static final String FIELD_SALT = "salt";
	public static final String FIELD_CODE_HASH = "codeHash";
	public static final String FIELD_ATTEMPTS = "attempts";

	private final StringRedisTemplate redisTemplate;

	@Override
	public boolean tryAcquireCooldown(String normalizedEmail, Duration ttl) {
		if (isBlank(normalizedEmail)) {
			return false;
		}
		Boolean acquired = redisTemplate.opsForValue().setIfAbsent(buildCooldownKey(normalizedEmail), "1", ttl);
		return Boolean.TRUE.equals(acquired);
	}

	@Override
	public void deleteCooldown(String normalizedEmail) {
		if (isBlank(normalizedEmail)) {
			return;
		}
		redisTemplate.delete(buildCooldownKey(normalizedEmail));
	}

	@Override
	public long incrementDailyCount(String normalizedEmail, String yyyymmdd, Duration ttl) {
		String key = buildDailyKey(normalizedEmail, yyyymmdd);
		Long count = redisTemplate.opsForValue().increment(key);
		if (count == null) {
			return 0L;
		}
		if (count == 1L) {
			redisTemplate.expire(key, ttl);
		}
		return count;
	}

	@Override
	public void decrementDailyCount(String normalizedEmail, String yyyymmdd) {
		if (isBlank(normalizedEmail) || isBlank(yyyymmdd)) {
			return;
		}
		String key = buildDailyKey(normalizedEmail, yyyymmdd);
		Long remaining = redisTemplate.opsForValue().decrement(key);
		if (remaining != null && remaining <= 0L) {
			redisTemplate.delete(key);
		}
	}

	@Override
	public void saveCode(String normalizedEmail, String salt, String codeHash, Duration ttl) {
		String key = buildCodeKey(normalizedEmail);
		redisTemplate.opsForHash().putAll(key, Map.of(
				FIELD_SALT, salt,
				FIELD_CODE_HASH, codeHash,
				FIELD_ATTEMPTS, "0"
		));
		redisTemplate.expire(key, ttl);
	}

	@Override
	public Optional<StoredVerificationCode> findCode(String normalizedEmail) {
		if (isBlank(normalizedEmail)) {
			return Optional.empty();
		}
		Map<Object, Object> entries = redisTemplate.opsForHash().entries(buildCodeKey(normalizedEmail));
		if (entries == null || entries.isEmpty()) {
			return Optional.empty();
		}
		Object saltObj = entries.get(FIELD_SALT);
		Object hashObj = entries.get(FIELD_CODE_HASH);
		if (saltObj == null || hashObj == null) {
			return Optional.empty();
		}
		String salt = saltObj.toString();
		String codeHash = hashObj.toString();
		if (salt.isBlank() || codeHash.isBlank()) {
			return Optional.empty();
		}
		int attempts = parseAttempts(entries.get(FIELD_ATTEMPTS));
		return Optional.of(new StoredVerificationCode(salt, codeHash, attempts));
	}

	@Override
	public int incrementAttempts(String normalizedEmail) {
		if (isBlank(normalizedEmail)) {
			return 0;
		}
		String key = buildCodeKey(normalizedEmail);
		Long updated = redisTemplate.opsForHash().increment(key, FIELD_ATTEMPTS, 1L);
		Long ttlSeconds = redisTemplate.getExpire(key, TimeUnit.SECONDS);
		if (ttlSeconds != null && ttlSeconds == -1L) {
			redisTemplate.delete(key);
		}
		return updated == null ? 1 : updated.intValue();
	}

	@Override
	public void deleteCode(String normalizedEmail) {
		if (isBlank(normalizedEmail)) {
			return;
		}
		redisTemplate.delete(buildCodeKey(normalizedEmail));
	}

	@Override
	public void saveVerificationToken(String token, String normalizedEmail, Duration ttl) {
		redisTemplate.opsForValue().set(buildTokenKey(token), normalizedEmail, ttl);
	}

	@Override
	public Optional<String> findVerifiedEmail(String token) {
		if (isBlank(token)) {
			return Optional.empty();
		}
		String email = redisTemplate.opsForValue().get(buildTokenKey(token));
		if (isBlank(email)) {
			return Optional.empty();
		}
		return Optional.of(email.trim());
	}

	@Override
	public Optional<String> consumeVerifiedEmail(String token) {
		if (isBlank(token)) {
			return Optional.empty();
		}
		String email = redisTemplate.opsForValue().getAndDelete(buildTokenKey(token));
		if (isBlank(email)) {
			return Optional.empty();
		}
		return Optional.of(email.trim());
	}

	public static String buildCooldownKey(String normalizedEmail) {
		return COOLDOWN_KEY_PREFIX + normalizedEmail;
	}

	public static String buildDailyKey(String normalizedEmail, String yyyymmdd) {
		return DAILY_KEY_PREFIX + normalizedEmail + ":" + yyyymmdd;
	}

	public static String buildCodeKey(String normalizedEmail) {
		return CODE_KEY_PREFIX + normalizedEmail;
	}

	public static String buildTokenKey(String token) {
		return TOKEN_KEY_PREFIX + token;
	}

	private int parseAttempts(Object rawAttempts) {
		if (rawAttempts == null) {
			return 0;
		}
		try {
			return Integer.parseInt(rawAttempts.toString().trim());
		} catch (NumberFormatException ignored) {
			return 0;
		}
	}

	private boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
