package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Redis 기반으로 이메일 회원가입 사전 6자리 인증코드(OTP), 재발송 쿨다운, 일일 발송 상한, 1회용 인증 토큰을 관리한다.
 *
 * <p>관리하는 Redis 키 구조와 TTL 의도는 다음과 같다.
 * <ul>
 *   <li>{@code auth:signup-verify:cooldown:{email}} (String {@code "1"}): {@code SET NX EX}로 재발송 쿨다운을 원자 선점한다.</li>
 *   <li>{@code auth:signup-verify:daily:{email}:{yyyyMMdd}} (String 카운터): KST 일자별 발송 횟수를 24시간 TTL로 추적한다.</li>
 *   <li>{@code auth:signup-verify:code:{email}} (Hash {@code salt}/{@code codeHash}/{@code attempts}): OTP 해시와 오입력 횟수를 코드 유효 TTL 동안 유지한다.</li>
 *   <li>{@code auth:signup-verify:token:{token}} (String 정규화 이메일): 인증 완료 1회용 토큰을 유지하며 {@code GETDEL}로 원자 소비한다.</li>
 * </ul>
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

	/**
	 * {@code SET NX EX} 명령으로 동일 이메일의 재발송 쿨다운 키를 원자 선점해 동시 다중 발송 경합을 차단한다.
	 */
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

	/**
	 * 일일 발송 카운터를 원자적으로 1 증가시키며, 최초 증가({@code count == 1}) 시점에만 TTL을 부여해 만료 시각이 밀리지 않게 유지한다.
	 */
	@Override
	public long incrementDailyCount(String normalizedEmail, String yyyymmdd, Duration ttl) {
		String key = buildDailyKey(normalizedEmail, yyyymmdd);
		Long count = redisTemplate.opsForValue().increment(key);
		if (count == null) {
			return 0L;
		}
		// 매 증가마다 expire를 재설정하면 24시간 윈도가 연장되므로 최초 1회 생성 시에만 TTL을 설정한다.
		if (count == 1L) {
			redisTemplate.expire(key, ttl);
		}
		return count;
	}

	/**
	 * 발송 실패나 일일 상한 초과 롤백 시 카운터를 1 차감하며, 0 이하가 되면 불필요한 키를 정리한다.
	 */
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

	/**
	 * 새 OTP의 salt·해시를 Hash에 덮어쓰고 누적 오입력 횟수를 0으로 초기화한 뒤 지정된 TTL을 설정한다.
	 */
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

	/**
	 * Hash의 {@code attempts} 필드를 {@code HINCRBY}로 원자 증가시킨다.
	 * 코드 조회 직후 키가 TTL 만료된 경계 시점에 {@code HINCRBY}가 실행되면 만료 없는 고아 Hash 키가 생성될 수 있으므로
	 * TTL이 {@code -1}인 경우 즉시 삭제해 메모리 잔류를 방지한다.
	 */
	@Override
	public int incrementAttempts(String normalizedEmail) {
		if (isBlank(normalizedEmail)) {
			return 0;
		}
		String key = buildCodeKey(normalizedEmail);
		Long updated = redisTemplate.opsForHash().increment(key, FIELD_ATTEMPTS, 1L);
		// findCode 직후 키가 만료되어 HINCRBY가 TTL 없는 빈 Hash를 새로 만든 경합 상황이면 즉시 정리한다.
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

	/**
	 * 인증 완료 토큰을 소비하지 않고 바인딩된 이메일만 조회한다(회원가입 중복 검사 전 사전 확인용).
	 */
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

	/**
	 * Redis {@code GETDEL} 명령으로 인증 완료 토큰에 바인딩된 이메일을 조회하는 동시에 키를 삭제해 1회용 원자 소비를 보장한다.
	 */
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
