package com.yakieum.domain.notification.service;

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

	@Test
	@DisplayName("Redis 예외 시 executeWithLock은 스킵하고 executeWithLockFailOpen은 Fail-Open으로 작업을 실행한다")
	void executeWithLockFailOpenRunsOnRedisFailureAndSkipsWhenLockedByOther() {
		when(valueOperations.setIfAbsent(eq("lock:failopen"), anyString(), eq(Duration.ofSeconds(50))))
				.thenThrow(new RuntimeException("Upstash down"));

		AtomicBoolean failClosedRan = new AtomicBoolean(false);
		boolean failClosedResult = lockManager.executeWithLock(
				"lock:failopen", Duration.ofSeconds(50), () -> failClosedRan.set(true)
		);
		assertThat(failClosedResult).isFalse();
		assertThat(failClosedRan).isFalse();

		AtomicBoolean failOpenRan = new AtomicBoolean(false);
		boolean failOpenResult = lockManager.executeWithLockFailOpen(
				"lock:failopen", Duration.ofSeconds(50), () -> failOpenRan.set(true)
		);
		assertThat(failOpenResult).isTrue();
		assertThat(failOpenRan).isTrue();
		verify(redisTemplate, never()).execute(any(RedisScript.class), anyList(), any());

		// 정상 Redis에서 타 인스턴스가 이미 보유(false) 중이면 Fail-Open에서도 실행하지 않는다
		when(valueOperations.setIfAbsent(eq("lock:held"), anyString(), eq(Duration.ofSeconds(50))))
				.thenReturn(false);
		AtomicBoolean heldRan = new AtomicBoolean(false);
		assertThat(lockManager.executeWithLockFailOpen("lock:held", Duration.ofSeconds(50), () -> heldRan.set(true)))
				.isFalse();
		assertThat(heldRan).isFalse();
	}
}
