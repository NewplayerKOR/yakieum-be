package com.phillog.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * RedisSchedulerLockManager 단위 테스트.
 */
class RedisSchedulerLockManagerTest {

	private StringRedisTemplate redisTemplate;
	private ValueOperations<String, String> valueOperations;
	private RedisSchedulerLockManager lockManager;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setUp() {
		redisTemplate = mock(StringRedisTemplate.class);
		valueOperations = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		lockManager = new RedisSchedulerLockManager(redisTemplate);
	}

	@Test
	@DisplayName("락 획득에 성공하면 작업을 실행하고 Lua 스크립트로 락을 안전 해제한다")
	void executeWithLockRunsTaskAndUnlocksWhenAcquired() {
		when(valueOperations.setIfAbsent(eq("lock:test"), anyString(), eq(Duration.ofSeconds(30))))
				.thenReturn(true);

		AtomicBoolean executed = new AtomicBoolean(false);
		boolean result = lockManager.executeWithLock("lock:test", Duration.ofSeconds(30), () -> executed.set(true));

		assertThat(result).isTrue();
		assertThat(executed).isTrue();
		verify(redisTemplate).execute(any(RedisScript.class), anyList(), anyString());
	}

	@Test
	@DisplayName("다른 인스턴스가 이미 락을 보유 중이면 작업을 실행하지 않고 false를 반환한다")
	void executeWithLockSkipsWhenNotAcquired() {
		when(valueOperations.setIfAbsent(eq("lock:test"), anyString(), eq(Duration.ofSeconds(30))))
				.thenReturn(false);

		AtomicBoolean executed = new AtomicBoolean(false);
		boolean result = lockManager.executeWithLock("lock:test", Duration.ofSeconds(30), () -> executed.set(true));

		assertThat(result).isFalse();
		assertThat(executed).isFalse();
		verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
	}
}
