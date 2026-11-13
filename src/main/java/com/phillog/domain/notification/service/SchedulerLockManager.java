package com.phillog.domain.notification.service;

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
}
