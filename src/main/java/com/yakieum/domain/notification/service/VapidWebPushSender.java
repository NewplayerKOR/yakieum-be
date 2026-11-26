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
 * VAPID(RFC 8292) 및 Payload 암호화(RFC 8291 AES128GCM + Urgency: HIGH)를 적용해
 * 실제 브라우저 Push 서비스로 발송하는 구현체.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "web-push.vapid", name = "enabled", havingValue = "true")
@RequiredArgsConstructor
public class VapidWebPushSender implements WebPushSender {

	static final int MAX_ERROR_BODY_SUMMARY_LENGTH = 300;

	private final WebPushProperties properties;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private PushService pushService;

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

	@Override
	public PushSendResult send(PushSubscription subscription, WebPushPayload payload) {
		try {
			byte[] payloadBytes = jsonMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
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
				EntityUtils.consumeQuietly(response.getEntity());
				return PushSendResult.success(subscription, statusCode);
			}

			String bodySummary = extractResponseBodySummary(response);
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
