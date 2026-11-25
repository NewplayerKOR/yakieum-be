package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬/테스트 환경에서 실제 외부 Push 서버 호출 없이 로그로 발송을 대체하는 Mock Sender.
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
