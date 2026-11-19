package com.phillog.domain.notification.event;

import com.phillog.domain.notification.service.WebPushNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 트랜잭션 커밋 완료(AFTER_COMMIT) 이후에만 비동기 Web Push 발송 및 인앱 이력 적재를 수행하는 이벤트 리스너.
 * DB 롤백 시 오발송을 원천 차단한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebPushEventListener {

	private final WebPushNotificationService webPushNotificationService;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onWebPushDispatch(WebPushDispatchEvent event) {
		if (event == null || event.targetUserIds().isEmpty() || event.payload() == null) {
			return;
		}
		try {
			if (event.referenceTime() != null) {
				webPushNotificationService.sendToUsersAsync(
						event.targetUserIds(),
						event.payload(),
						event.referenceTime()
				);
			} else {
				webPushNotificationService.sendToUsersAsync(
						event.targetUserIds(),
						event.payload()
				);
			}
		} catch (RuntimeException e) {
			log.error("트랜잭션 커밋 후 Web Push 발송 처리 중 오류가 발생했습니다: {}", e.getMessage(), e);
		}
	}
}
