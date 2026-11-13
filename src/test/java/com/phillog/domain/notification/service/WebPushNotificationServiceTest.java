package com.phillog.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.PushSendStatus;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * WebPushNotificationService의 Virtual Threads 비동기 발송 및 만료 구독 비활성화 단위 테스트.
 */
class WebPushNotificationServiceTest {

	private PushSubscriptionRepository pushSubscriptionRepository;
	private WebPushSender webPushSender;
	private ExecutorService virtualExecutor;
	private WebPushNotificationService notificationService;

	@BeforeEach
	void setUp() {
		pushSubscriptionRepository = mock(PushSubscriptionRepository.class);
		webPushSender = mock(WebPushSender.class);
		virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();
		notificationService = new WebPushNotificationService(
				pushSubscriptionRepository,
				webPushSender,
				virtualExecutor
		);
	}

	@AfterEach
	void tearDown() {
		virtualExecutor.close();
	}

	@Test
	@DisplayName("Virtual Thread Executor를 사용해 다수 구독자에게 비동기 발송하고 GONE(410) 구독은 비활성화한다")
	void sendToUsersAsyncUsesVirtualThreadsAndDeactivatesGoneSubscriptions() {
		User user1 = User.builder().email("u1@phillog.com").name("사용자1").authProvider(AuthProvider.LOCAL).build();
		User user2 = User.builder().email("u2@phillog.com").name("사용자2").authProvider(AuthProvider.LOCAL).build();

		PushSubscription activeSub = PushSubscription.builder()
				.user(user1)
				.endpoint("https://fcm.googleapis.com/fcm/send/ok")
				.p256dh("p1")
				.auth("a1")
				.active(true)
				.build();
		ReflectionTestUtils.setField(activeSub, "id", 10L);

		PushSubscription goneSub = PushSubscription.builder()
				.user(user2)
				.endpoint("https://fcm.googleapis.com/fcm/send/gone")
				.p256dh("p2")
				.auth("a2")
				.active(true)
				.build();
		ReflectionTestUtils.setField(goneSub, "id", 20L);

		WebPushPayload payload = new WebPushPayload("복약 알림", "아침 약 복용 시간입니다.", "/intake-logs", "intake-1");

		when(pushSubscriptionRepository.findActiveEnabledByUserIds(List.of(1L, 2L)))
				.thenReturn(List.of(activeSub, goneSub));

		AtomicBoolean ranOnVirtualThread = new AtomicBoolean(false);
		when(webPushSender.send(activeSub, payload)).thenAnswer(invocation -> {
			ranOnVirtualThread.set(Thread.currentThread().isVirtual());
			return PushSendResult.success(activeSub, 201);
		});
		when(webPushSender.send(goneSub, payload)).thenAnswer(invocation -> {
			ranOnVirtualThread.compareAndSet(true, Thread.currentThread().isVirtual());
			return PushSendResult.gone(goneSub, 410);
		});

		List<PushSendResult> results = notificationService.sendToUsersAsync(List.of(1L, 2L), payload).join();

		assertThat(ranOnVirtualThread).isTrue();
		assertThat(results).hasSize(2);
		assertThat(results).extracting(PushSendResult::status)
				.containsExactlyInAnyOrder(PushSendStatus.SUCCESS, PushSendStatus.GONE);
		assertThat(activeSub.isActive()).isTrue();
		assertThat(goneSub.isActive()).isFalse();
		verify(pushSubscriptionRepository).saveAll(List.of(goneSub));
	}

	@Test
	@DisplayName("활성 구독이 없으면 발송기를 호출하지 않고 빈 결과를 반환한다")
	void sendToUsersAsyncReturnsEmptyWhenNoActiveSubscriptions() {
		when(pushSubscriptionRepository.findActiveEnabledByUserIds(List.of(1L))).thenReturn(List.of());

		List<PushSendResult> results = notificationService.sendToUserAsync(
				1L,
				new WebPushPayload("알림", "내용", null, null)
		).join();

		assertThat(results).isEmpty();
		verify(webPushSender, never()).send(any(), any());
	}
}
