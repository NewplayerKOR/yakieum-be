package com.phillog.domain.notification.service;

import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.PushSubscription;

/**
 * Web Push 단건 발송 인터페이스.
 */
public interface WebPushSender {

	PushSendResult send(PushSubscription subscription, WebPushPayload payload);
}
