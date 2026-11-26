package com.yakieum.domain.notification.event;

/**
 * 도메인 트랜잭션 커밋 이후(AFTER_COMMIT) 서버리스 스케줄러 Smart Gate 캐시를 무효화하기 위한 이벤트.
 */
public record SchedulerDueCacheInvalidationEvent(String reason) {

	public static SchedulerDueCacheInvalidationEvent of(String reason) {
		return new SchedulerDueCacheInvalidationEvent(reason);
	}
}
