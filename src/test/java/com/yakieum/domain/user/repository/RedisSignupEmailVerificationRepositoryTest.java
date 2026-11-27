package com.yakieum.domain.user.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yakieum.domain.user.repository.SignupEmailVerificationRepository.StoredVerificationCode;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * RedisSignupEmailVerificationRepository 단위 테스트
 * (쿨다운, 일일 발송 카운터, Hash 기반 코드·시도 횟수, 1회용 토큰 GETDEL 소비 및 공백 방어 검증).
 */
@ExtendWith(MockitoExtension.class)
class RedisSignupEmailVerificationRepositoryTest {

	@Mock
	private StringRedisTemplate redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	@Mock
	private HashOperations<String, Object, Object> hashOperations;

	@Test
	@DisplayName("쿨다운 선점(SET NX EX)·삭제 및 일일 발송 카운터 증가·만료·롤백 감소가 정상 동작한다")
	void cooldownAndDailyCounterWorkAsExpected() {
		RedisSignupEmailVerificationRepository repository = new RedisSignupEmailVerificationRepository(redisTemplate);
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);

		String cooldownKey = "auth:signup-verify:cooldown:user@yakieum.com";
		when(valueOperations.setIfAbsent(cooldownKey, "1", Duration.ofSeconds(60))).thenReturn(true);
		assertThat(repository.tryAcquireCooldown("user@yakieum.com", Duration.ofSeconds(60))).isTrue();

		when(valueOperations.setIfAbsent(cooldownKey, "1", Duration.ofSeconds(60))).thenReturn(false);
		assertThat(repository.tryAcquireCooldown("user@yakieum.com", Duration.ofSeconds(60))).isFalse();

		repository.deleteCooldown("user@yakieum.com");
		verify(redisTemplate).delete(cooldownKey);

		String dailyKey = "auth:signup-verify:daily:user@yakieum.com:20261127";
		when(valueOperations.increment(dailyKey)).thenReturn(1L, 2L);
		assertThat(repository.incrementDailyCount("user@yakieum.com", "20261127", Duration.ofHours(24))).isEqualTo(1L);
		verify(redisTemplate).expire(dailyKey, Duration.ofHours(24));

		assertThat(repository.incrementDailyCount("user@yakieum.com", "20261127", Duration.ofHours(24))).isEqualTo(2L);

		when(valueOperations.decrement(dailyKey)).thenReturn(1L, 0L);
		repository.decrementDailyCount("user@yakieum.com", "20261127");
		verify(redisTemplate, never()).delete(dailyKey);

		repository.decrementDailyCount("user@yakieum.com", "20261127");
		verify(redisTemplate).delete(dailyKey);
	}

	@Test
	@DisplayName("인증코드 Hash 저장·조회·시도 횟수 원자적 증가(영구키 -1 TTL 방어 포함)·삭제가 정상 동작한다")
	void codeHashSaveFindIncrementAndDeleteWork() {
		RedisSignupEmailVerificationRepository repository = new RedisSignupEmailVerificationRepository(redisTemplate);
		when(redisTemplate.opsForHash()).thenReturn(hashOperations);

		String codeKey = "auth:signup-verify:code:user@yakieum.com";
		repository.saveCode("user@yakieum.com", "salt-abc", "hash-xyz", Duration.ofSeconds(300));
		verify(hashOperations).putAll(eq(codeKey), eq(Map.of(
				"salt", "salt-abc",
				"codeHash", "hash-xyz",
				"attempts", "0"
		)));
		verify(redisTemplate).expire(codeKey, Duration.ofSeconds(300));

		when(hashOperations.entries(codeKey)).thenReturn(Map.of(
				"salt", "salt-abc",
				"codeHash", "hash-xyz",
				"attempts", "2"
		));
		assertThat(repository.findCode("user@yakieum.com"))
				.contains(new StoredVerificationCode("salt-abc", "hash-xyz", 2));

		when(hashOperations.entries(codeKey)).thenReturn(Map.of("salt", "only-salt"));
		assertThat(repository.findCode("user@yakieum.com")).isEmpty();

		when(hashOperations.entries(codeKey)).thenReturn(Map.of());
		assertThat(repository.findCode("user@yakieum.com")).isEmpty();

		when(hashOperations.increment(codeKey, "attempts", 1L)).thenReturn(3L);
		when(redisTemplate.getExpire(codeKey, TimeUnit.SECONDS)).thenReturn(240L);
		assertThat(repository.incrementAttempts("user@yakieum.com")).isEqualTo(3);
		verify(redisTemplate, never()).delete(codeKey);

		// 만료 직후 HINCRBY로 영구 키(-1)가 생성된 경우 즉시 삭제 방어
		when(hashOperations.increment(codeKey, "attempts", 1L)).thenReturn(1L);
		when(redisTemplate.getExpire(codeKey, TimeUnit.SECONDS)).thenReturn(-1L);
		assertThat(repository.incrementAttempts("user@yakieum.com")).isEqualTo(1);
		verify(redisTemplate).delete(codeKey);
	}

	@Test
	@DisplayName("1회용 verificationToken 저장·사전 조회·GETDEL 원자적 소비가 prefix 키로 정상 동작한다")
	void verificationTokenSaveFindAndConsumeWork() {
		RedisSignupEmailVerificationRepository repository = new RedisSignupEmailVerificationRepository(redisTemplate);
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);

		String tokenKey = "auth:signup-verify:token:tok-xyz";
		repository.saveVerificationToken("tok-xyz", "user@yakieum.com", Duration.ofSeconds(900));
		verify(valueOperations).set(tokenKey, "user@yakieum.com", Duration.ofSeconds(900));

		when(valueOperations.get(tokenKey)).thenReturn("user@yakieum.com");
		assertThat(repository.findVerifiedEmail("tok-xyz")).contains("user@yakieum.com");

		when(valueOperations.getAndDelete(tokenKey)).thenReturn("user@yakieum.com");
		assertThat(repository.consumeVerifiedEmail("tok-xyz")).contains("user@yakieum.com");

		when(valueOperations.getAndDelete("auth:signup-verify:token:missing")).thenReturn(null);
		assertThat(repository.consumeVerifiedEmail("missing")).isEmpty();
	}

	@Test
	@DisplayName("null 또는 공백 인자 전달 시 Redis를 호출하지 않고 안전하게 반환한다")
	void blankArgumentsAreIgnoredSafely() {
		RedisSignupEmailVerificationRepository repository = new RedisSignupEmailVerificationRepository(redisTemplate);

		assertThat(repository.tryAcquireCooldown(null, Duration.ofSeconds(60))).isFalse();
		assertThat(repository.tryAcquireCooldown("   ", Duration.ofSeconds(60))).isFalse();
		repository.deleteCooldown(" ");
		repository.decrementDailyCount("", "20261127");
		repository.decrementDailyCount("user@yakieum.com", " ");
		assertThat(repository.findCode(null)).isEmpty();
		assertThat(repository.incrementAttempts("  ")).isZero();
		repository.deleteCode(null);
		assertThat(repository.findVerifiedEmail(" ")).isEmpty();
		assertThat(repository.consumeVerifiedEmail(null)).isEmpty();

		verifyNoInteractions(redisTemplate);
	}
}
