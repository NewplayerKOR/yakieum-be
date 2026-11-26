package com.yakieum.domain.notification.service;

import java.time.Duration;

/**
 * 다중 인스턴스 환경에서 스케줄러 중복 실행을 방지하기 위한 분산 락 관리자.
 */
public interface SchedulerLockManager {

	/**
	 * 지정된 락 키를 획득한 경우에만 작업을 실행하고 종료 후 락을 해제한다.
	 *
	 * @return 락 획득 및 실행 여부
	 */
	boolean executeWithLock(String lockKey, Duration ttl, Runnable task);

	/**
	 * 분산 락을 우선 획득해 작업을 실행하되, Redis 연결 장애 시에는 Fail-Open으로 작업을 실행한다.
	 * 타 인스턴스가 정상적으로 락을 보유 중(setIfAbsent == false)인 경우에는 실행하지 않고 false를 반환한다.
	 *
	 * @return 작업 실행 여부
	 */
	default boolean executeWithLockFailOpen(String lockKey, Duration ttl, Runnable task) {
		return executeWithLock(lockKey, ttl, task);
	}
}
