package com.yakieum.domain.notification.dto;

import com.yakieum.domain.notification.entity.PushSubscription;

/**
 * 단일 Push 구독 단말에 대한 Web Push 발송 결과와 HTTP 상태 코드를 담는다.
 * {@code WebPushNotificationService}가 발송 결과 집계 및 만료({@link PushSendStatus#GONE}) 구독
 * 일괄 비활성화 대상 추출에 사용한다.
 */
public record PushSendResult(
		Long subscriptionId,
		String endpoint,
		PushSendStatus status,
		// Push 서비스 HTTP 응답 코드이며 네트워크 예외 등 응답 수신 전 실패 시 0을 기록한다.
		int httpStatus,
		String errorMessage
) {
	/**
	 * Push 서비스가 2xx 응답으로 알림을 수락한 성공 결과를 생성한다.
	 *
	 * @param subscription 발송 대상 구독 엔티티
	 * @param httpStatus   Push 서비스가 반환한 2xx HTTP 상태 코드
	 * @return 성공 상태의 {@link PushSendResult}
	 */
	public static PushSendResult success(PushSubscription subscription, int httpStatus) {
		return new PushSendResult(
				subscription.getId(),
				subscription.getEndpoint(),
				PushSendStatus.SUCCESS,
				httpStatus,
				null
		);
	}

	/**
	 * Push 서비스가 구독 만료·해지(HTTP 404 또는 410)를 응답한 결과를 생성한다.
	 * 호출 측이 해당 구독을 비활성화 대상으로 분류하는 기준이 된다.
	 *
	 * @param subscription 만료가 감지된 구독 엔티티
	 * @param httpStatus   Push 서비스가 반환한 404 또는 410 상태 코드
	 * @return 만료({@link PushSendStatus#GONE}) 상태의 {@link PushSendResult}
	 */
	public static PushSendResult gone(PushSubscription subscription, int httpStatus) {
		return new PushSendResult(
				subscription.getId(),
				subscription.getEndpoint(),
				PushSendStatus.GONE,
				httpStatus,
				"만료되었거나 해지된 Push 구독입니다."
		);
	}

	/**
	 * 네트워크 예외나 404/410 외 비정상 응답으로 발송에 실패한 결과를 생성한다.
	 *
	 * @param subscription 발송 대상 구독 엔티티
	 * @param httpStatus   Push 서비스 HTTP 상태 코드(응답 수신 전 예외이면 {@code 0})
	 * @param errorMessage 실패 원인 요약 메시지
	 * @return 실패({@link PushSendStatus#FAILED}) 상태의 {@link PushSendResult}
	 */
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
