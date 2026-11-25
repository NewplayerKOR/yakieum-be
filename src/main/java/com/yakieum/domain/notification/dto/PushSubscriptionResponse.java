package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.PushSubscription;

/**
 * PWA Web Push 구독 등록 응답 DTO.
 */
public record PushSubscriptionResponse(
		Long subscriptionId,
		String endpoint,
		boolean active
) {
	public static PushSubscriptionResponse from(PushSubscription subscription) {
		return new PushSubscriptionResponse(
				subscription.getId(),
				subscription.getEndpoint(),
				subscription.isActive()
		);
	}
}
