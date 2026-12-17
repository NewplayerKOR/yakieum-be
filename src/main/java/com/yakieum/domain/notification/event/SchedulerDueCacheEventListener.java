package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.service.SchedulerDueCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 도메인 트랜잭션 커밋 완료({@code AFTER_COMMIT}) 이후에만 Upstash Redis Smart Gate 캐시를 무효화하는 이벤트 리스너이다.
 *
 * <p>트랜잭션 내부에서 즉시 캐시를 삭제하지 않고 {@code AFTER_COMMIT} 단계로 지연함으로써
 * 롤백된 트랜잭션의 불필요한 무효화를 막고, 커밋 전에 동시 진입한 스케줄러 tick이 아직 반영되지 않은
 * 구버전 DB 데이터를 읽어 잘못된 다음 도래 시각을 다시 캐싱하는 경합을 차단한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchedulerDueCacheEventListener {

	private final SchedulerDueCacheService schedulerDueCacheService;

	/**
	 * 트랜잭션 커밋 후 Smart Gate 캐시 키를 삭제한다.
	 * 비트랜잭션 컨텍스트에서 직접 발행된 무효화 이벤트도 누락되지 않도록 {@code fallbackExecution = true}를 유지한다.
	 *
	 * @param event 캐시 무효화 사유를 담은 도메인 이벤트
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
	public void onInvalidate(SchedulerDueCacheInvalidationEvent event) {
		if (event == null) {
			return;
		}
		log.debug("스케줄러 Smart Gate 캐시를 무효화합니다. reason={}", event.reason());
		schedulerDueCacheService.invalidate();
	}
}
