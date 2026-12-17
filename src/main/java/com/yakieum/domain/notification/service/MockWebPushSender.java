package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬·테스트 환경에서 실제 외부 Push 서버를 호출하지 않고 로그 출력으로 발송을 대체하는 Mock Sender이다.
 *
 * <p>{@code web-push.vapid.enabled=false}이거나 설정이 생략된 경우 기본 빈으로 등록되며,
 * Virtual Thread 실행 여부를 로그로 확인하고 HTTP 201 성공 결과를 반환한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "web-push.vapid", name = "enabled", havingValue = "false", matchIfMissing = true)
public class MockWebPushSender implements WebPushSender {

	@Override
	public PushSendResult send(PushSubscription subscription, WebPushPayload payload) {
		log.info(
				"[MockWebPush] thread={} virtual={} subscriptionId={} endpoint={} title=\"{}\" body=\"{}\"",
				Thread.currentThread().getName(),
				Thread.currentThread().isVirtual(),
				subscription.getId(),
				subscription.getEndpoint(),
				payload.title(),
				payload.body()
		);
		return PushSendResult.success(subscription, 201);
	}
}
