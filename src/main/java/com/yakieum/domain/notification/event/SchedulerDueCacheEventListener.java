package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.service.SchedulerDueCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 트랜잭션 커밋 완료(AFTER_COMMIT) 이후 Upstash Redis Smart Gate 캐시를 무효화하는 이벤트 리스너.
 * 롤백 트랜잭션에서의 불필요한 무효화와 커밋 전 동시 tick 조회 경합을 방지한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchedulerDueCacheEventListener {

	private final SchedulerDueCacheService schedulerDueCacheService;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onInvalidate(SchedulerDueCacheInvalidationEvent event) {
		if (event == null) {
			return;
		}
		log.debug("스케줄러 Smart Gate 캐시를 무효화합니다. reason={}", event.reason());
		schedulerDueCacheService.invalidate();
	}
}
