package com.yakieum.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.notification.config.SchedulingTriggerProperties;
import java.time.Duration;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * SchedulerDueCacheService 단위 테스트 (Redis Smart Gate 히트·미스·TTL 상한·비활성화·Fail-Open).
 */
class SchedulerDueCacheServiceTest {

	private StringRedisTemplate redisTemplate;
	private ValueOperations<String, String> valueOperations;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		redisTemplate = mock(StringRedisTemplate.class);
		valueOperations = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
	}

	@Test
	@DisplayName("Redis에 유효한 다음 도래 시각이 있으면 파싱해 반환한다")
	void findNextDueEpochSecReturnsCachedValue() {
		SchedulerDueCacheService service = new SchedulerDueCacheService(
				redisTemplate,
				new SchedulingTriggerProperties("secret", true)
		);
		when(valueOperations.get(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY)).thenReturn("1795694400");

		OptionalLong result = service.findNextDueEpochSec();

		assertThat(result).isPresent();
		assertThat(result.getAsLong()).isEqualTo(1_795_694_400L);
	}

	@Test
	@DisplayName("dueCacheEnabled가 false이면 Redis 조회·저장·삭제를 수행하지 않고 빈 값을 반환한다")
	void disabledCacheBypassesRedis() {
		SchedulerDueCacheService service = new SchedulerDueCacheService(
				redisTemplate,
				new SchedulingTriggerProperties("secret", false)
		);

		assertThat(service.findNextDueEpochSec()).isEmpty();
		service.cacheNextDueEpochSec(1_795_694_400L, 1_795_690_000L);
		service.invalidate();

		verify(redisTemplate, never()).opsForValue();
		verify(redisTemplate, never()).delete(anyString());
	}

	@Test
	@DisplayName("Redis 조회 오류 또는 손상된 값이면 Fail-Open으로 OptionalLong.empty()를 반환한다")
	void findNextDueEpochSecFailsOpenOnErrorOrMalformedValue() {
		SchedulerDueCacheService service = new SchedulerDueCacheService(
				redisTemplate,
				new SchedulingTriggerProperties("secret", true)
		);
		when(valueOperations.get(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY))
				.thenThrow(new RuntimeException("Upstash timeout"));

		assertThat(service.findNextDueEpochSec()).isEmpty();

		doReturn("not-a-number").when(valueOperations).get(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);
		assertThat(service.findNextDueEpochSec()).isEmpty();
	}

	@Test
	@DisplayName("캐시 저장 시 TTL은 잔여 시간과 최대 6시간(21600초) 중 최솟값을 적용하고 잔여 시간이 0 이하이면 무효화한다")
	void cacheNextDueEpochSecAppliesBoundedTtlAndInvalidatesWhenPast() {
		SchedulerDueCacheService service = new SchedulerDueCacheService(
				redisTemplate,
				new SchedulingTriggerProperties("secret", true)
		);

		// 잔여 300초 -> TTL 300초
		service.cacheNextDueEpochSec(1_700_000_300L, 1_700_000_000L);
		verify(valueOperations).set(
				SchedulerDueCacheService.NEXT_DUE_CACHE_KEY,
				"1700000300",
				Duration.ofSeconds(300L)
		);

		// 잔여 36000초(10시간) -> 최대 21600초(6시간) 상한 적용
		service.cacheNextDueEpochSec(1_700_036_000L, 1_700_000_000L);
		verify(valueOperations).set(
				SchedulerDueCacheService.NEXT_DUE_CACHE_KEY,
				"1700036000",
				Duration.ofSeconds(SchedulerDueCacheService.MAX_CACHE_TTL_SECONDS)
		);

		// 잔여 0초 이하 또는 null -> 무효화(DEL)
		service.cacheNextDueEpochSec(1_700_000_000L, 1_700_000_000L);
		service.cacheNextDueEpochSec(null, 1_700_000_000L);
		verify(redisTemplate, times(2)).delete(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);
	}

	@Test
	@DisplayName("캐시 저장·무효화 중 Redis 예외가 발생해도 예외를 전파하지 않고 격리한다")
	void cacheAndInvalidateIsolateRedisExceptions() {
		SchedulerDueCacheService service = new SchedulerDueCacheService(
				redisTemplate,
				new SchedulingTriggerProperties("secret", true)
		);
		doThrow(new RuntimeException("write failed"))
				.when(valueOperations).set(anyString(), anyString(), any(Duration.class));
		when(redisTemplate.delete(eq(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY)))
				.thenThrow(new RuntimeException("delete failed"));

		service.cacheNextDueEpochSec(1_700_000_600L, 1_700_000_000L);
		service.invalidate();
	}
}
