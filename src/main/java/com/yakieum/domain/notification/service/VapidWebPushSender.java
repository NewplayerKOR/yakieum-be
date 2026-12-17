package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.config.WebPushProperties;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Security;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Urgency;
import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.util.EntityUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * VAPID(RFC 8292) 서명과 {@code AES128GCM}(RFC 8291, {@code Urgency: HIGH}) 페이로드 암호화를 적용해
 * 실제 브라우저 Push 서비스로 알림을 발송하는 구현체이다.
 *
 * <p>{@code web-push.vapid.enabled=true}일 때만 활성화되며, 외부 Push 게이트웨이의 응답 코드를
 * 성공({@code 2xx}), 구독 만료({@code 404}/{@code 410}), 일시·기타 오류로 분류해 호출자에게 반환한다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "web-push.vapid", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class VapidWebPushSender implements WebPushSender {

	// 외부 Push 게이트웨이의 장문 HTML·JSON 오류 본문이 로그를 과도하게 오염시키지 않도록 제한하는 최대 길이이다.
	static final int MAX_ERROR_BODY_SUMMARY_LENGTH = 300;

	private final WebPushProperties properties;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private PushService pushService;

	/**
	 * 빈 초기화 시 BouncyCastle JCE 프로바이더를 등록하고 VAPID 키쌍으로 {@link PushService}를 구성한다.
	 *
	 * <p>P-256 ECDSA VAPID 서명과 {@code AES128GCM} 암호화에 BouncyCastle 프로바이더가 필요하므로
	 * 미등록 시 최초 1회 등록하며, 키 누락 상태에서의 기동을 막기 위해 즉시 예외를 발생시킨다.
	 */
	@PostConstruct
	void initialize() throws GeneralSecurityException {
		if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
			Security.addProvider(new BouncyCastleProvider());
		}
		if (properties.publicKey() == null || properties.publicKey().isBlank()
				|| properties.privateKey() == null || properties.privateKey().isBlank()) {
			throw new IllegalStateException("VAPID Web Push가 활성화되었으나 publicKey/privateKey가 설정되지 않았습니다.");
		}
		this.pushService = new PushService(properties.publicKey(), properties.privateKey(), properties.subject());
	}

	/**
	 * 페이로드를 UTF-8 JSON으로 직렬화해 {@code AES128GCM} 암호화 발송을 수행하고 응답 상태를 분류한다.
	 *
	 * <p>개별 단말 발송 실패나 네트워크 예외는 예외를 전파하지 않고 {@code FAILED}로 변환해
	 * 같은 배치의 다른 구독 단말 발송이 중단되지 않도록 격리한다.
	 */
	@Override
	public PushSendResult send(PushSubscription subscription, WebPushPayload payload) {
		try {
			byte[] payloadBytes = jsonMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
			// 복약 알림은 도즈 모드 기기에서도 지연 없이 깨어나야 하므로 Urgency.HIGH를 지정한다.
			Notification notification = Notification.builder()
					.endpoint(subscription.getEndpoint())
					.userPublicKey(subscription.getP256dh())
					.userAuth(subscription.getAuth())
					.payload(payloadBytes)
					.ttl(properties.ttlSeconds())
					.urgency(Urgency.HIGH)
					.build();

			HttpResponse response = pushService.send(notification, Encoding.AES128GCM);
			int statusCode = response.getStatusLine().getStatusCode();

			if (statusCode >= 200 && statusCode < 300) {
				// Apache HttpClient 커넥션 풀 누수를 막기 위해 성공 응답 본문도 반드시 소비한다.
				EntityUtils.consumeQuietly(response.getEntity());
				return PushSendResult.success(subscription, statusCode);
			}

			String bodySummary = extractResponseBodySummary(response);
			// HTTP 404/410은 브라우저 구독이 만료되거나 취소된 상태이므로 상위 서비스가 자동 비활성화하도록 GONE으로 분류한다.
			if (statusCode == 404 || statusCode == 410) {
				log.info(
						"만료된 Push 구독 감지(HTTP {}): subscriptionId={}, body={}",
						statusCode,
						subscription.getId(),
						bodySummary
				);
				return PushSendResult.gone(subscription, statusCode);
			}

			String reason = response.getStatusLine().getReasonPhrase();
			log.warn(
					"Web Push 발송 실패(HTTP {} {}): subscriptionId={}, body={}",
					statusCode,
					reason,
					subscription.getId(),
					bodySummary
			);
			return PushSendResult.failed(subscription, statusCode, reason);
		} catch (Exception ex) {
			log.warn("Web Push 발송 중 예외 발생: subscriptionId={}", subscription.getId(), ex);
			return PushSendResult.failed(subscription, 0, ex.getMessage());
		}
	}

	/**
	 * 오류 응답 본문을 한 줄 로그 요약 문자열로 정규화해 추출한다.
	 * 파싱 중 예외가 발생해도 HTTP 엔티티 스트림을 정리해 커넥션 누수를 방지한다.
	 */
	private String extractResponseBodySummary(HttpResponse response) {
		if (response == null) {
			return "";
		}
		HttpEntity entity = response.getEntity();
		if (entity == null) {
			return "";
		}
		try {
			String rawBody = EntityUtils.toString(entity, StandardCharsets.UTF_8);
			if (rawBody == null || rawBody.isBlank()) {
				return "";
			}
			String normalized = rawBody.replaceAll("[\\r\\n\\t]+", " ").trim();
			if (normalized.length() <= MAX_ERROR_BODY_SUMMARY_LENGTH) {
				return normalized;
			}
			return normalized.substring(0, MAX_ERROR_BODY_SUMMARY_LENGTH - 3) + "...";
		} catch (IOException | RuntimeException ex) {
			EntityUtils.consumeQuietly(entity);
			return "(응답 본문 추출 실패)";
		}
	}
}
