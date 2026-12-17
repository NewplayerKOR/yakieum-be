package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;

/**
 * 단건 Web Push 발송 전략을 추상화하는 인터페이스이다.
 *
 * <p>{@code web-push.vapid.enabled} 설정에 따라 실제 외부 Push 서비스로 암호화 발송하는
 * {@link VapidWebPushSender}와 로컬·테스트용 {@link MockWebPushSender} 중 하나가 주입된다.
 */
public interface WebPushSender {

	/**
	 * 지정된 구독 단말로 페이로드를 발송하고 결과 상태({@code SUCCESS}, {@code GONE}, {@code FAILED})를 반환한다.
	 *
	 * @param subscription 대상 브라우저 Push 구독 정보
	 * @param payload 전송할 알림 페이로드
	 * @return HTTP 상태와 만료 여부를 분류한 단건 발송 결과
	 */
	PushSendResult send(PushSubscription subscription, WebPushPayload payload);
}
