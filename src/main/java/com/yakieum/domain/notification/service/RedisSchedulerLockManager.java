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
 * Redis {@code SET NX EX}와 소유자 토큰 대조 Lua 스크립트 기반의 스케줄러 분산 락 구현체이다.
 *
 * <p>실행마다 고유 UUID 토큰을 락 값으로 저장하고 해제 시 Lua 스크립트로 토큰 일치 여부를
 * 원자적으로 검증한 뒤 삭제한다. 이를 통해 작업이 TTL을 초과해 락이 만료된 뒤
 * 다른 인스턴스가 새로 획득한 락을 잘못 해제하는 경합 사고를 차단한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisSchedulerLockManager implements SchedulerLockManager {

	// 락 소유자 토큰(ARGV[1])이 현재 키 값과 일치할 때만 삭제하는 원자적 해제 Lua 스크립트이다.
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

	/**
	 * Redis {@code SET NX EX}로 분산 락을 시도하고 장애 정책({@code failOpenOnError})에 따라 작업을 실행한다.
	 *
	 * <p>Redis 예외 시 {@code failOpenOnError=true}(서버리스 Cloud Scheduler HTTP 트리거 경로)는
	 * 복약 알림 누락을 막기 위해 작업을 그대로 실행하며, {@code false}(내장 스케줄러 경로)는
	 * 중복 실행을 보수적으로 차단하기 위해 이번 주기를 건너뛴다.
	 */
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

	// 해제 실패는 이미 완료된 배치 결과를 깨지 않도록 예외를 삼키며, 만료 시간(TTL)에 의해 자동 회수된다.
	private void releaseQuietly(String lockKey, String lockToken) {
		try {
			redisTemplate.execute(UNLOCK_SCRIPT, List.of(lockKey), lockToken);
		} catch (Exception ex) {
			log.warn("Redis 분산 락 해제 중 오류가 발생했습니다. lockKey={}", lockKey, ex);
		}
	}
}
