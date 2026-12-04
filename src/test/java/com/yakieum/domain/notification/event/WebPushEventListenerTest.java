package com.yakieum.domain.notification.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.notification.config.WebPushProperties;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.service.WebPushNotificationService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * WebPushEventListener 단위 테스트 (Cloud Run 응답 전 제한 시간 대기 및 타임아웃·예외 격리).
 */
class WebPushEventListenerTest {

	@Test
	@DisplayName("정상 비동기 발송 시 CompletableFuture가 완료될 때까지 제한 시간 내에 대기한 뒤 반환한다")
	void onWebPushDispatchAwaitsCompletionWithinTimeout() {
		WebPushNotificationService notificationService = mock(WebPushNotificationService.class);
		WebPushProperties properties = new WebPushProperties(false, "", "", "mailto:admin@yakieum.com", 3600, 3000L);
		WebPushEventListener listener = new WebPushEventListener(notificationService, properties);

		WebPushPayload payload = samplePayload();
		OffsetDateTime now = OffsetDateTime.parse("2026-11-26T09:00:00+09:00");
		AtomicBoolean finished = new AtomicBoolean(false);

		CompletableFuture<List<PushSendResult>> delayedFuture = CompletableFuture.supplyAsync(() -> {
			try {
				Thread.sleep(60L);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			finished.set(true);
			return List.of();
		});
		when(notificationService.sendToUsersAsync(eq(List.of(1L)), eq(payload), eq(now)))
				.thenReturn(delayedFuture);

		listener.onWebPushDispatch(WebPushDispatchEvent.forUser(1L, payload, now));

		assertThat(finished).isTrue();
	}

	@Test
	@DisplayName("발송 완료 대기가 awaitDispatchTimeoutMs를 초과하면 예외를 전파하지 않고 격리한다")
	void onWebPushDispatchIsolatesTimeoutException() {
		WebPushNotificationService notificationService = mock(WebPushNotificationService.class);
		WebPushProperties properties = new WebPushProperties(false, "", "", "mailto:admin@yakieum.com", 3600, 50L);
		WebPushEventListener listener = new WebPushEventListener(notificationService, properties);

		WebPushPayload payload = samplePayload();
		CompletableFuture<List<PushSendResult>> neverCompleting = new CompletableFuture<>();
		when(notificationService.sendToUsersAsync(eq(List.of(1L)), eq(payload))).thenReturn(neverCompleting);

		assertThatCode(() -> listener.onWebPushDispatch(WebPushDispatchEvent.forUsers(List.of(1L), payload)))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("비동기 ExecutionException 및 동기 RuntimeException이 발생해도 호출 트랜잭션 응답으로 전파하지 않는다")
	void onWebPushDispatchIsolatesAsyncAndSyncExceptions() {
		WebPushNotificationService notificationService = mock(WebPushNotificationService.class);
		WebPushProperties properties = new WebPushProperties(false, "", "", "mailto:admin@yakieum.com", 3600, 1000L);
		WebPushEventListener listener = new WebPushEventListener(notificationService, properties);

		WebPushPayload payload = samplePayload();
		when(notificationService.sendToUsersAsync(eq(List.of(1L)), eq(payload)))
				.thenReturn(CompletableFuture.failedFuture(new IllegalStateException("gateway failure")));

		assertThatCode(() -> listener.onWebPushDispatch(WebPushDispatchEvent.forUsers(List.of(1L), payload)))
				.doesNotThrowAnyException();

		when(notificationService.sendToUsersAsync(eq(List.of(2L)), eq(payload)))
				.thenThrow(new RuntimeException("sync failure"));

		assertThatCode(() -> listener.onWebPushDispatch(WebPushDispatchEvent.forUsers(List.of(2L), payload)))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("null 또는 수신자 없는 이벤트는 발송 서비스를 호출하지 않고 즉시 반환한다")
	void onWebPushDispatchIgnoresEmptyEvent() {
		WebPushNotificationService notificationService = mock(WebPushNotificationService.class);
		WebPushProperties properties = new WebPushProperties(false, "", "", "mailto:admin@yakieum.com", 3600, 1000L);
		WebPushEventListener listener = new WebPushEventListener(notificationService, properties);

		listener.onWebPushDispatch(null);
		listener.onWebPushDispatch(WebPushDispatchEvent.forUsers(List.of(), samplePayload()));
		listener.onWebPushDispatch(WebPushDispatchEvent.forUsers(List.of(1L), null));

		verify(notificationService, never()).sendToUsersAsync(any(), any());
		verify(notificationService, never()).sendToUsersAsync(any(), any(), any());
	}

	@Test
	@DisplayName("트랜잭션 외부 대기 스코프(WebPushDispatchAwaitContext)가 활성화된 경우 리스너는 블로킹하지 않고 Future만 등록 후 즉시 반환한다")
	void onWebPushDispatchRegistersFutureWithoutBlockingWhenAwaitContextActive() {
		WebPushNotificationService notificationService = mock(WebPushNotificationService.class);
		WebPushProperties properties = new WebPushProperties(false, "", "", "mailto:admin@yakieum.com", 3600, 3000L);
		WebPushEventListener listener = new WebPushEventListener(notificationService, properties);

		WebPushPayload payload = samplePayload();
		CompletableFuture<List<PushSendResult>> pendingFuture = new CompletableFuture<>();
		when(notificationService.sendToUsersAsync(eq(List.of(1L)), eq(payload))).thenReturn(pendingFuture);

		WebPushDispatchAwaitContext.open();
		try {
			listener.onWebPushDispatch(WebPushDispatchEvent.forUsers(List.of(1L), payload));
			List<CompletableFuture<List<PushSendResult>>> registered = WebPushDispatchAwaitContext.closeAndDrain();
			assertThat(registered).containsExactly(pendingFuture);
			assertThat(pendingFuture.isDone()).isFalse();
		} finally {
			WebPushDispatchAwaitContext.closeAndDrain();
		}
	}

	private WebPushPayload samplePayload() {
		return new WebPushPayload(
				"복약 시간 알림",
				"홍길동님의 [비타민D] 복용 시간입니다.",
				"/profiles/1/intake-logs",
				"intake-reminder-1",
				Map.of("type", "INTAKE_REMINDER", "profileId", 1L)
		);
	}
}
