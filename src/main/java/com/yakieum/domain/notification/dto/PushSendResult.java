package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.PushSubscription;

/**
 * Web Push 단건 발송 결과 DTO.
 */
public record PushSendResult(
		Long subscriptionId,
		String endpoint,
		PushSendStatus status,
		int httpStatus,
		String errorMessage
) {
	public static PushSendResult success(PushSubscription subscription, int httpStatus) {
		return new PushSendResult(
				subscription.getId(),
				subscription.getEndpoint(),
				PushSendStatus.SUCCESS,
				httpStatus,
				null
		);
	}

	public static PushSendResult gone(PushSubscription subscription, int httpStatus) {
		return new PushSendResult(
				subscription.getId(),
				subscription.getEndpoint(),
				PushSendStatus.GONE,
				httpStatus,
				"만료되었거나 해지된 Push 구독입니다."
		);
	}

	public static PushSendResult failed(PushSubscription subscription, int httpStatus, String errorMessage) {
		return new PushSendResult(
				subscription.getId(),
				subscription.getEndpoint(),
				PushSendStatus.FAILED,
				httpStatus,
				errorMessage
		);
	}
}
