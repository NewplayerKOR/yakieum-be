package com.yakieum.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import com.yakieum.domain.notification.config.WebPushProperties;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.PushSendStatus;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.interfaces.ECPrivateKey;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jce.spec.ECNamedCurveParameterSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 실제 NIST P-256 키쌍 및 로컬 인프로세스 HTTP 서버 기반 VapidWebPushSender 단위 테스트.
 * RFC 8291 Encoding.AES128GCM, Urgency: high 헤더, VAPID 서명, 2xx/404/410/4xx/5xx 응답 처리 및
 * 300자 본문 요약 로깅(민감정보 미노출)을 종단 간 검증한다.
 */
class VapidWebPushSenderTest {

	private HttpServer httpServer;
	private int serverPort;
	private AtomicInteger responseStatus;
	private AtomicReference<String> responseBody;
	private AtomicReference<Headers> capturedHeaders;
	private AtomicReference<byte[]> capturedBody;

	private String vapidPublicKey;
	private String vapidPrivateKey;
	private String userPublicKey;
	private String userAuth;
	private VapidWebPushSender sender;

	@BeforeAll
	static void registerBouncyCastle() {
		if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
			Security.addProvider(new BouncyCastleProvider());
		}
	}

	@BeforeEach
	void setUp() throws Exception {
		responseStatus = new AtomicInteger(201);
		responseBody = new AtomicReference<>("");
		capturedHeaders = new AtomicReference<>();
		capturedBody = new AtomicReference<>();

		httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		httpServer.createContext("/push", exchange -> {
			Headers headersCopy = new Headers();
			headersCopy.putAll(exchange.getRequestHeaders());
			capturedHeaders.set(headersCopy);
			capturedBody.set(exchange.getRequestBody().readAllBytes());

			byte[] respBytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(responseStatus.get(), respBytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(respBytes);
			}
		});
		httpServer.start();
		serverPort = httpServer.getAddress().getPort();

		KeyPair vapidKeyPair = generateP256KeyPair();
		vapidPublicKey = base64Url(Utils.encode((ECPublicKey) vapidKeyPair.getPublic()));
		vapidPrivateKey = base64Url(Utils.encode((ECPrivateKey) vapidKeyPair.getPrivate()));

		KeyPair userKeyPair = generateP256KeyPair();
		userPublicKey = base64Url(Utils.encode((ECPublicKey) userKeyPair.getPublic()));
		byte[] authBytes = new byte[16];
		new SecureRandom().nextBytes(authBytes);
		userAuth = base64Url(authBytes);

		WebPushProperties properties = new WebPushProperties(
				true,
				vapidPublicKey,
				vapidPrivateKey,
				"mailto:admin@yakieum.com",
				3600,
				8000L
		);
		sender = new VapidWebPushSender(properties);
		sender.initialize();
	}

	@AfterEach
	void tearDown() {
		if (httpServer != null) {
			httpServer.stop(0);
		}
	}

	@Test
	@DisplayName("실제 P-256 키쌍으로 AES128GCM 암호화, Urgency: high, TTL 및 VAPID Authorization 헤더를 전송하고 201 SUCCESS를 반환한다")
	void sendUsesAes128GcmAndHighUrgencyHeaderWithRealP256Keys() {
		PushSubscription subscription = createSubscription(101L);
		WebPushPayload payload = new WebPushPayload(
				"[약이음] 알림 테스트",
				"이 기기에서 약이음 복약 알림을 정상적으로 수신할 수 있습니다.",
				"/settings?tab=notifications",
				"yakieum-test-notification",
				Map.of("type", "TEST_NOTIFICATION")
		);

		PushSendResult result = sender.send(subscription, payload);

		assertThat(result.status()).isEqualTo(PushSendStatus.SUCCESS);
		assertThat(result.httpStatus()).isEqualTo(201);

		Headers headers = capturedHeaders.get();
		assertThat(headers).isNotNull();
		assertThat(headers.getFirst("Content-Encoding")).isEqualTo("aes128gcm");
		assertThat(headers.getFirst("Urgency")).isEqualTo("high");
		assertThat(headers.getFirst("TTL")).isEqualTo("3600");
		assertThat(headers.getFirst("Authorization"))
				.isNotNull()
				.startsWith("vapid t=")
				.contains(", k=");

		byte[] encryptedBytes = capturedBody.get();
		assertThat(encryptedBytes).isNotEmpty();
		String bodyAsText = new String(encryptedBytes, StandardCharsets.UTF_8);
		assertThat(bodyAsText).doesNotContain("알림 테스트");
	}

	@Test
	@DisplayName("404 또는 410 응답 수신 시 만료 구독(GONE) 결과를 반환한다")
	void sendReturnsGoneOn404And410() {
		PushSubscription subscription = createSubscription(102L);
		WebPushPayload payload = samplePayload();

		responseStatus.set(410);
		responseBody.set("{\"reason\":\"Unregistered\"}");
		PushSendResult gone410 = sender.send(subscription, payload);
		assertThat(gone410.status()).isEqualTo(PushSendStatus.GONE);
		assertThat(gone410.httpStatus()).isEqualTo(410);

		responseStatus.set(404);
		responseBody.set("Not Found");
		PushSendResult gone404 = sender.send(subscription, payload);
		assertThat(gone404.status()).isEqualTo(PushSendStatus.GONE);
		assertThat(gone404.httpStatus()).isEqualTo(404);
	}

	@Test
	@DisplayName("4xx/5xx 실패 시 FAILED를 반환하고 응답 본문은 최대 300자 요약으로만 로깅하며 민감정보는 노출하지 않는다")
	void sendLogsTruncatedErrorBodySummaryWithoutSecretsOn4xxAnd5xx() {
		Logger logger = (Logger) LoggerFactory.getLogger(VapidWebPushSender.class);
		ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
		listAppender.start();
		logger.addAppender(listAppender);

		try {
			PushSubscription subscription = createSubscription(103L);
			String longErrorBody = "VapidPkHashMismatch\n" + "E".repeat(400);
			responseStatus.set(400);
			responseBody.set(longErrorBody);

			PushSendResult failed400 = sender.send(subscription, samplePayload());

			assertThat(failed400.status()).isEqualTo(PushSendStatus.FAILED);
			assertThat(failed400.httpStatus()).isEqualTo(400);

			assertThat(listAppender.list).isNotEmpty();
			String warnMessage = listAppender.list.getLast().getFormattedMessage();
			assertThat(warnMessage).contains("subscriptionId=103");
			assertThat(warnMessage).contains("VapidPkHashMismatch");
			assertThat(warnMessage).endsWith("...");
			assertThat(warnMessage).doesNotContain(vapidPrivateKey);
			assertThat(warnMessage).doesNotContain(userPublicKey);
			assertThat(warnMessage).doesNotContain(userAuth);
			assertThat(warnMessage).doesNotContain(subscription.getEndpoint());

			String bodyPart = warnMessage.substring(warnMessage.indexOf("body=") + "body=".length());
			assertThat(bodyPart.length()).isLessThanOrEqualTo(VapidWebPushSender.MAX_ERROR_BODY_SUMMARY_LENGTH);

			responseStatus.set(500);
			responseBody.set("Internal Gateway Error");
			PushSendResult failed500 = sender.send(subscription, samplePayload());
			assertThat(failed500.status()).isEqualTo(PushSendStatus.FAILED);
			assertThat(failed500.httpStatus()).isEqualTo(500);
		} finally {
			logger.detachAppender(listAppender);
		}
	}

	@Test
	@DisplayName("VAPID 공개키 또는 개인키가 비어 있으면 initialize 시 IllegalStateException이 발생한다")
	void initializeThrowsWhenKeysAreBlank() {
		VapidWebPushSender invalidSender = new VapidWebPushSender(
				new WebPushProperties(true, "", "", "mailto:admin@yakieum.com", 3600, 8000L)
		);

		assertThatThrownBy(invalidSender::initialize)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("publicKey/privateKey");
	}

	private PushSubscription createSubscription(Long id) {
		User user = User.builder()
				.email("vapid@yakieum.com")
				.name("김약이음")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		PushSubscription subscription = PushSubscription.builder()
				.user(user)
				.endpoint("http://127.0.0.1:" + serverPort + "/push/sub-" + id)
				.p256dh(userPublicKey)
				.auth(userAuth)
				.active(true)
				.build();
		ReflectionTestUtils.setField(subscription, "id", id);
		return subscription;
	}

	private WebPushPayload samplePayload() {
		return new WebPushPayload(
				"복약 시간 알림",
				"김약이음님의 [비타민D] 복용 시간입니다.",
				"/profiles/1/intake-logs",
				"intake-reminder-1",
				Map.of("type", "INTAKE_REMINDER", "profileId", 1L)
		);
	}

	private KeyPair generateP256KeyPair() throws Exception {
		ECNamedCurveParameterSpec parameterSpec = ECNamedCurveTable.getParameterSpec("prime256v1");
		KeyPairGenerator generator = KeyPairGenerator.getInstance("ECDH", BouncyCastleProvider.PROVIDER_NAME);
		generator.initialize(parameterSpec, new SecureRandom());
		return generator.generateKeyPair();
	}

	private String base64Url(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
