package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.PushSubscription;

/**
 * PWA Web Push 단말 구독 등록({@code POST /api/v1/notifications/subscriptions}) 응답을 담는다
 * (API_SPEC.md 10.1절).
 */
public record PushSubscriptionResponse(
		Long subscriptionId,
		String endpoint,
		boolean active
) {
	/**
	 * 저장되거나 재활성화된 {@link PushSubscription} 엔티티를 구독 응답 DTO로 변환한다.
	 *
	 * @param subscription 저장된 Web Push 구독 엔티티
	 * @return 변환된 {@link PushSubscriptionResponse}
	 */
	public static PushSubscriptionResponse from(PushSubscription subscription) {
		return new PushSubscriptionResponse(
				subscription.getId(),
				subscription.getEndpoint(),
				subscription.isActive()
		);
	}
}
