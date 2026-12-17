package com.yakieum.domain.notification.dto;

/**
 * Web Push 단건 발송의 결과 상태를 정의하는 Enum이다.
 */
public enum PushSendStatus {
	// Push 서비스가 2xx 응답으로 알림 수신을 수락한 상태이다.
	SUCCESS,
	// 단말 구독이 만료·해지되어 Push 서비스가 HTTP 404 또는 410을 응답한 상태이다.
	GONE,
	// 네트워크 오류, 타임아웃 또는 404/410 외 비정상 응답으로 발송에 실패한 상태이다.
	FAILED
}
