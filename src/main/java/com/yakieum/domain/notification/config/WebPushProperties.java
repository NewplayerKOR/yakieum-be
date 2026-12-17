package com.yakieum.domain.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * PWA Web Push 발송을 위한 VAPID(RFC 8292) 인증 키쌍과 비동기 발송 완료 대기 설정({@code web-push.vapid.*})을 바인딩한다.
 * {@code VapidWebPushSender}의 Push 서비스 서명과 {@code WebPushDispatchAwaitAdvisor}·테스트 푸시 진단의
 * 응답 전 완료 대기 상한 제어에 사용한다.
 *
 * @param enabled                실제 VAPID 기반 Web Push 발송 활성화 여부({@code false}이면 Mock 발송 구현체를 사용한다)
 * @param publicKey              VAPID 서명 및 브라우저 구독 등록에 사용하는 공개키(환경변수로 주입하며 코드에 실제 값을 기재하지 않는다)
 * @param privateKey             VAPID JWT 서명에 사용하는 개인키(환경변수로 주입하며 코드에 실제 값을 기재하지 않는다)
 * @param subject                Push 서비스 운영자 식별 연락처 URI(비어 있으면 기본 {@code mailto:} 주소로 보정한다)
 * @param ttlSeconds             오프라인 단말을 위해 Push 서비스가 메시지를 보관하는 최대 시간(초 단위, 0 이하이면 3600초로 보정한다)
 * @param awaitDispatchTimeoutMs Cloud Run 등 서버리스 환경에서 HTTP 응답 종료 전 비동기 Web Push 발송과
 *                               인앱 이력 적재 완료를 기다리는 최대 시간(밀리초, 0 이하이면 {@value #DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS}ms로 보정한다)
 */
@ConfigurationProperties(prefix = "web-push.vapid")
public record WebPushProperties(
		boolean enabled,
		String publicKey,
		String privateKey,
		String subject,
		int ttlSeconds,
		long awaitDispatchTimeoutMs
) {

	// 프로퍼티가 누락되거나 0 이하로 지정되었을 때 적용하는 비동기 Web Push 완료 대기 기본 상한(8초)이다.
	public static final long DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS = 8000L;

	/**
	 * 비어 있거나 유효하지 않은 선택 설정값에 안전한 운영 기본값을 보정한다.
	 * {@code subject} 누락 시 기본 연락처를 채우고, {@code ttlSeconds}는 1시간(3600초),
	 * {@code awaitDispatchTimeoutMs}는 8000ms로 보정해 무제한 대기나 잘못된 Push 헤더 전송을 방지한다.
	 */
	public WebPushProperties {
		if (subject == null || subject.isBlank()) {
			subject = "mailto:admin@yakieum.com";
		}
		if (ttlSeconds <= 0) {
			ttlSeconds = 3600;
		}
		if (awaitDispatchTimeoutMs <= 0L) {
			awaitDispatchTimeoutMs = DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS;
		}
	}
}
