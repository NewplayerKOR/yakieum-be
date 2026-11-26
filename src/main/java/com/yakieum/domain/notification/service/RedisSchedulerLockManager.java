package com.yakieum.domain.notification.service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Redis SET NX EX 및 Lua 스크립트 기반 스케줄러 분산 락 구현체.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisSchedulerLockManager implements SchedulerLockManager {

	private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
			"if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
			Long.class
	);

	private final StringRedisTemplate redisTemplate;

	@Override
	public boolean executeWithLock(String lockKey, Duration ttl, Runnable task) {
		return executeInternal(lockKey, ttl, task, false);
	}

	@Override
	public boolean executeWithLockFailOpen(String lockKey, Duration ttl, Runnable task) {
		return executeInternal(lockKey, ttl, task, true);
	}

	private boolean executeInternal(String lockKey, Duration ttl, Runnable task, boolean failOpenOnError) {
		String lockToken = UUID.randomUUID().toString();
		boolean acquired;
		try {
			acquired = Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(lockKey, lockToken, ttl));
		} catch (Exception ex) {
			if (failOpenOnError) {
				log.warn("Redis 분산 락 획득 중 오류가 발생하여 Fail-Open으로 스케줄 작업을 실행합니다. lockKey={}", lockKey, ex);
				task.run();
				return true;
			}
			log.warn("Redis 분산 락 획득 중 오류가 발생하여 이번 스케줄 실행을 건너뜁니다. lockKey={}", lockKey, ex);
			return false;
		}

		if (!acquired) {
			log.debug("다른 인스턴스가 스케줄러 락을 보유 중입니다. lockKey={}", lockKey);
			return false;
		}

		try {
			task.run();
			return true;
		} finally {
			releaseQuietly(lockKey, lockToken);
		}
	}

	private void releaseQuietly(String lockKey, String lockToken) {
		try {
			redisTemplate.execute(UNLOCK_SCRIPT, List.of(lockKey), lockToken);
		} catch (Exception ex) {
			log.warn("Redis 분산 락 해제 중 오류가 발생했습니다. lockKey={}", lockKey, ex);
		}
	}
}
