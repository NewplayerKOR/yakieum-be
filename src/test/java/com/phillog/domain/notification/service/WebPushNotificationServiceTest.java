package com.phillog.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.PushSendStatus;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * WebPushNotificationService의 Virtual Threads 비동기 발송, 만료 구독 비활성화,
 * 알림 유형별 토글 차단, 방해 금지 시간(자정 경계·주간·타임존) Web Push 억제 및 인앱 이력 적재 단위 테스트.
 */
class WebPushNotificationServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private PushSubscriptionRepository pushSubscriptionRepository;
	private PushSubscriptionService pushSubscriptionService;
	private UserRepository userRepository;
	private NotificationHistoryService notificationHistoryService;
	private WebPushSender webPushSender;
	private ExecutorService virtualExecutor;
	private Clock fixedClock;
	private WebPushNotificationService notificationService;

	@BeforeEach
	void setUp() {
		pushSubscriptionRepository = mock(PushSubscriptionRepository.class);
		pushSubscriptionService = mock(PushSubscriptionService.class);
		userRepository = mock(UserRepository.class);
		notificationHistoryService = mock(NotificationHistoryService.class);
		webPushSender = mock(WebPushSender.class);
		virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();
		fixedClock = Clock.fixed(Instant.parse("2026-11-19T03:00:00Z"), KST); // 12:00 KST
		notificationService = new WebPushNotificationService(
				pushSubscriptionRepository,
				pushSubscriptionService,
				userRepository,
				notificationHistoryService,
				webPushSender,
				virtualExecutor,
				fixedClock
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
		ReflectionTestUtils.setField(user1, "id", 1L);
		User user2 = User.builder().email("u2@phillog.com").name("사용자2").authProvider(AuthProvider.LOCAL).build();
		ReflectionTestUtils.setField(user2, "id", 2L);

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

		WebPushPayload payload = new WebPushPayload(
				"복약 알림",
				"아침 약 복용 시간입니다.",
				"/profiles/10/intake-logs",
				"intake-1",
				Map.of("type", "INTAKE_REMINDER", "profileId", 10L)
		);

		when(userRepository.findAllById(any())).thenReturn(List.of(user1, user2));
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
		verify(notificationHistoryService).recordNotifications(
				eq(List.of(user1, user2)),
				eq(NotificationType.INTAKE_REMINDER),
				eq(payload)
		);
		verify(pushSubscriptionService).deactivateSubscriptionsByIds(List.of(20L));
	}

	@Test
	@DisplayName("활성 구독이 없어도 인앱 알림 이력은 적재하고 Web Push 발송기는 호출하지 않는다")
	void sendToUsersAsyncRecordsHistoryAndReturnsEmptyWhenNoActiveSubscriptions() {
		User user = User.builder().email("u1@phillog.com").name("사용자1").authProvider(AuthProvider.LOCAL).build();
		ReflectionTestUtils.setField(user, "id", 1L);
		WebPushPayload payload = new WebPushPayload(
				"알림",
				"내용",
				"/profiles/1/intake-logs",
				"tag-1",
				Map.of("type", "INTAKE_REMINDER", "profileId", 1L)
		);

		when(userRepository.findAllById(any())).thenReturn(List.of(user));
		when(pushSubscriptionRepository.findActiveEnabledByUserIds(List.of(1L))).thenReturn(List.of());

		List<PushSendResult> results = notificationService.sendToUserAsync(1L, payload).join();

		assertThat(results).isEmpty();
		verify(notificationHistoryService).recordNotifications(
				eq(List.of(user)),
				eq(NotificationType.INTAKE_REMINDER),
				eq(payload)
		);
		verify(webPushSender, never()).send(any(), any());
	}

	@Test
	@DisplayName("자정 경계 방해 금지 시간대(22:00~07:00)에는 Web Push를 억제하되 인앱 알림 이력은 정상 적재한다")
	void sendToUserAsyncSuppressesWebPushDuringMidnightQuietHoursButRecordsHistory() {
		User quietUser = User.builder()
				.email("quiet@phillog.com")
				.name("방해금지회원")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.quietHoursEnabled(true)
				.quietStartTime(LocalTime.of(22, 0))
				.quietEndTime(LocalTime.of(7, 0))
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(quietUser, "id", 1L);

		WebPushPayload payload = new WebPushPayload(
				"복약 시간 알림",
				"홍길동님의 [비타민D] 복용 시간입니다.",
				"/profiles/10/intake-logs",
				"intake-reminder-1",
				Map.of("type", "INTAKE_REMINDER", "profileId", 10L)
		);
		when(userRepository.findAllById(any())).thenReturn(List.of(quietUser));

		// 23:30 KST (방해 금지 구간 내)
		OffsetDateTime lateNight = OffsetDateTime.parse("2026-11-19T23:30:00+09:00");
		List<PushSendResult> lateResults = notificationService.sendToUserAsync(1L, payload, lateNight).join();

		assertThat(lateResults).isEmpty();
		verify(notificationHistoryService).recordNotifications(
				eq(List.of(quietUser)),
				eq(NotificationType.INTAKE_REMINDER),
				eq(payload)
		);
		verify(pushSubscriptionRepository, never()).findActiveEnabledByUserIds(any());
		verify(webPushSender, never()).send(any(), any());

		// 02:15 KST (자정 넘긴 방해 금지 구간 내)
		OffsetDateTime earlyMorning = OffsetDateTime.parse("2026-11-20T02:15:00+09:00");
		List<PushSendResult> earlyResults = notificationService.sendToUserAsync(1L, payload, earlyMorning).join();
		assertThat(earlyResults).isEmpty();
		verify(pushSubscriptionRepository, never()).findActiveEnabledByUserIds(any());

		// 07:00 KST (종료 경계: [start, end) 반열린 구간이므로 발송 허용)
		OffsetDateTime endBoundary = OffsetDateTime.parse("2026-11-20T07:00:00+09:00");
		when(pushSubscriptionRepository.findActiveEnabledByUserIds(List.of(1L))).thenReturn(List.of());
		notificationService.sendToUserAsync(1L, payload, endBoundary).join();
		verify(pushSubscriptionRepository).findActiveEnabledByUserIds(List.of(1L));
	}

	@Test
	@DisplayName("유형별 수신 토글이 false인 사용자는 Web Push와 인앱 알림 이력 모두 발송·적재하지 않는다")
	void sendToUserAsyncSkipsBothPushAndHistoryWhenNotificationTypeToggleDisabled() {
		User mutedCaregiver = User.builder()
				.email("muted@phillog.com")
				.name("토글해제회원")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.receiveCaregiverTakenAlert(false)
				.build();
		ReflectionTestUtils.setField(mutedCaregiver, "id", 2L);

		WebPushPayload payload = new WebPushPayload(
				"복약 완료 알림",
				"어머니님의 [혈압약] 복약을 홍길동님이 완료 기록했습니다.",
				"/profiles/12/intake-logs",
				"intake-taken-100",
				Map.of("type", "CAREGIVER_TAKEN_ALERT", "profileId", 12L)
		);
		when(userRepository.findAllById(any())).thenReturn(List.of(mutedCaregiver));

		List<PushSendResult> results = notificationService.sendToUserAsync(2L, payload).join();

		assertThat(results).isEmpty();
		verify(notificationHistoryService, never()).recordNotifications(any(), any(), any());
		verify(pushSubscriptionRepository, never()).findActiveEnabledByUserIds(any());
		verify(webPushSender, never()).send(any(), any());
	}

	@Test
	@DisplayName("방해 금지 시간은 수신자의 User.timezone 기준 로컬 시각으로 주간 구간(13:00~15:00)을 판정한다")
	void quietHoursEvaluatesUsingUserTimezoneForDaytimeWindow() {
		User nyUser = User.builder()
				.email("ny@phillog.com")
				.name("뉴욕회원")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.quietHoursEnabled(true)
				.quietStartTime(LocalTime.of(13, 0))
				.quietEndTime(LocalTime.of(15, 0))
				.timezone("America/New_York")
				.build();

		// 2026-11-19T18:30:00Z == 13:30 America/New_York (EST, UTC-5) -> 방해 금지 구간 내
		assertThat(nyUser.isInQuietHours(OffsetDateTime.parse("2026-11-19T18:30:00Z"))).isTrue();
		// 2026-11-19T20:00:00Z == 15:00 America/New_York -> 종료 경계(구간 외)
		assertThat(nyUser.isInQuietHours(OffsetDateTime.parse("2026-11-19T20:00:00Z"))).isFalse();
	}
}
