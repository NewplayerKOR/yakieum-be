package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;

/**
 * Web Push 단건 발송 인터페이스.
 */
public interface WebPushSender {

	PushSendResult send(PushSubscription subscription, WebPushPayload payload);
}
