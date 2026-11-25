package com.yakieum.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * RedisRateLimiter 단위 테스트.
 */
class RedisRateLimiterTest {

	private StringRedisTemplate stringRedisTemplate;
	private ValueOperations<String, String> valueOperations;
	private RedisRateLimiter rateLimiter;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		stringRedisTemplate = mock(StringRedisTemplate.class);
		valueOperations = mock(ValueOperations.class);
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
		rateLimiter = new RedisRateLimiter(stringRedisTemplate);
	}

	@Test
	@DisplayName("최초 요청 시 윈도우 TTL을 설정하고 한도 내에서는 남은 횟수를 반환하며 초과 시 Retry-After와 함께 차단한다")
	void checkAndConsumeAllowsWithinLimitAndRejectsOverLimit() {
		String key = "rate-limit:auth:login:ip:127.0.0.1";
		when(valueOperations.increment(key)).thenReturn(1L, 2L, 3L);
		when(stringRedisTemplate.getExpire(key, TimeUnit.SECONDS)).thenReturn(45L);

		RateLimitDecision first = rateLimiter.checkAndConsume(key, 2, 60L);
		RateLimitDecision second = rateLimiter.checkAndConsume(key, 2, 60L);
		RateLimitDecision third = rateLimiter.checkAndConsume(key, 2, 60L);

		verify(stringRedisTemplate).expire(key, Duration.ofSeconds(60L));
		assertThat(first.allowed()).isTrue();
		assertThat(first.remaining()).isEqualTo(1L);
		assertThat(second.allowed()).isTrue();
		assertThat(second.remaining()).isZero();
		assertThat(third.allowed()).isFalse();
		assertThat(third.remaining()).isZero();
		assertThat(third.retryAfterSeconds()).isEqualTo(45L);
	}

	@Test
	@DisplayName("Redis 연결 장애 시 Fail-Open 정책으로 요청을 허용한다")
	void checkAndConsumeFailsOpenOnRedisError() {
		String key = "rate-limit:drugs:search:user:1";
		when(valueOperations.increment(key)).thenThrow(new RedisConnectionFailureException("Redis unavailable"));

		RateLimitDecision decision = rateLimiter.checkAndConsume(key, 30, 60L);

		assertThat(decision.allowed()).isTrue();
		assertThat(decision.limit()).isEqualTo(30L);
	}
}
