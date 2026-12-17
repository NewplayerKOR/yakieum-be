package com.yakieum.domain.notification.service;

import java.time.Duration;

/**
 * 다중 인스턴스 환경에서 스케줄러 배치 작업의 중복 실행을 방지하기 위한 분산 락 관리자 인터페이스이다.
 */
public interface SchedulerLockManager {

	/**
	 * 지정된 락 키를 획득한 경우에만 작업을 실행하고 종료 후 락을 해제한다.
	 * 락 저장소 장애 시에는 중복 실행을 막기 위해 작업을 건너뛰는 Fail-Closed 정책을 따른다.
	 *
	 * @param lockKey 작업별 고유 분산 락 키
	 * @param ttl 비정상 종료 시 자동 해제를 보장하는 락 만료 시간
	 * @param task 락 획득 성공 시 실행할 배치 작업
	 * @return 락을 획득해 작업을 실행했으면 {@code true}, 경합이나 장애로 건너뛰었으면 {@code false}
	 */
	boolean executeWithLock(String lockKey, Duration ttl, Runnable task);

	/**
	 * 분산 락을 우선 획득해 작업을 실행하되, Redis 연결 장애 시에는 Fail-Open으로 작업을 실행한다.
	 *
	 * <p>다른 인스턴스가 정상적으로 락을 보유 중인 경우({@code setIfAbsent == false})에는 중복을 막기 위해
	 * 실행하지 않고 {@code false}를 반환하며, Redis 자체 장애로 알림 배치가 전면 중단되는 상황만 우회한다.
	 *
	 * @param lockKey 작업별 고유 분산 락 키
	 * @param ttl 비정상 종료 시 자동 해제를 보장하는 락 만료 시간
	 * @param task 락 획득 또는 장애 우회 시 실행할 배치 작업
	 * @return 작업을 실행했으면 {@code true}, 타 인스턴스 보유로 건너뛰었으면 {@code false}
	 */
	default boolean executeWithLockFailOpen(String lockKey, Duration ttl, Runnable task) {
		return executeWithLock(lockKey, ttl, task);
	}
}
