package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.config.WebPushProperties;
import com.yakieum.domain.notification.dto.NotificationTestResponse;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.PushSendStatus;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Java 25 Virtual Threads 기반 비동기 Web Push 알림 발송, 알림 세부 설정·방해 금지 시간 판정,
 * 인앱 이력 적재 및 테스트 알림 즉시 진단 서비스.
 */
@Slf4j
@Service
public class WebPushNotificationService {

	private static final String TEST_NOTIFICATION_TITLE = "[약이음] 알림 테스트";
	private static final String TEST_NOTIFICATION_BODY = "이 기기에서 약이음 복약 알림을 정상적으로 수신할 수 있습니다.";
	private static final String TEST_NOTIFICATION_URL = "/settings?tab=notifications";
	private static final String TEST_NOTIFICATION_TAG = "yakieum-test-notification";
	private static final String TEST_NOTIFICATION_TYPE = "TEST_NOTIFICATION";

	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final PushSubscriptionService pushSubscriptionService;
	private final UserRepository userRepository;
	private final NotificationHistoryService notificationHistoryService;
	private final WebPushSender webPushSender;
	private final ExecutorService notificationExecutor;
	private final Clock notificationClock;
	private final WebPushProperties webPushProperties;

	public WebPushNotificationService(
			PushSubscriptionRepository pushSubscriptionRepository,
			PushSubscriptionService pushSubscriptionService,
			UserRepository userRepository,
			NotificationHistoryService notificationHistoryService,
			WebPushSender webPushSender,
			@Qualifier("notificationExecutor") ExecutorService notificationExecutor,
			@Qualifier("notificationClock") Clock notificationClock,
			WebPushProperties webPushProperties
	) {
		this.pushSubscriptionRepository = pushSubscriptionRepository;
		this.pushSubscriptionService = pushSubscriptionService;
		this.userRepository = userRepository;
		this.notificationHistoryService = notificationHistoryService;
		this.webPushSender = webPushSender;
		this.notificationExecutor = notificationExecutor;
		this.notificationClock = notificationClock;
		this.webPushProperties = webPushProperties;
	}

	/**
	 * 단일 회원의 활성 구독 단말에 현재 시각 기준으로 비동기 알림을 발송한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUserAsync(Long userId, WebPushPayload payload) {
		return sendToUserAsync(userId, payload, OffsetDateTime.now(notificationClock));
	}

	/**
	 * 단일 회원의 활성 구독 단말에 지정 기준 시각으로 방해 금지 시간을 평가해 비동기 알림을 발송한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUserAsync(
			Long userId,
			WebPushPayload payload,
			OffsetDateTime referenceTime
	) {
		if (userId == null) {
			return CompletableFuture.completedFuture(List.of());
		}
		return sendToUsersAsync(List.of(userId), payload, referenceTime);
	}

	/**
	 * 여러 회원의 활성 구독 단말에 현재 시각 기준으로 병렬 비동기 발송하고 만료(GONE) 구독을 정리한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUsersAsync(
			Collection<Long> userIds,
			WebPushPayload payload
	) {
		return sendToUsersAsync(userIds, payload, OffsetDateTime.now(notificationClock));
	}

	/**
	 * 여러 회원의 알림 수신 설정(pushEnabled, 유형별 토글, 방해 금지 시간)을 평가해
	 * 인앱 알림 이력을 적재하고, 비방해금지 시간대 대상의 활성 구독 단말에 Virtual Threads로 비동기 발송한다.
	 * DB 조회·이력 적재까지 모두 notificationExecutor(Virtual Thread) 내부에서 실행해
	 * 호출 스레드의 외부 트랜잭션 커넥션과 중첩 점유되지 않도록 분리한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUsersAsync(
			Collection<Long> userIds,
			WebPushPayload payload,
			OffsetDateTime referenceTime
	) {
		if (userIds == null || userIds.isEmpty() || payload == null) {
			return CompletableFuture.completedFuture(List.of());
		}

		LinkedHashSet<Long> distinctUserIds = userIds.stream()
				.filter(Objects::nonNull)
				.collect(Collectors.toCollection(LinkedHashSet::new));
		if (distinctUserIds.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		OffsetDateTime effectiveTime = referenceTime != null ? referenceTime : OffsetDateTime.now(notificationClock);
		return CompletableFuture.supplyAsync(
				() -> executeDispatch(distinctUserIds, payload, effectiveTime),
				notificationExecutor
		).thenCompose(Function.identity());
	}

	private CompletableFuture<List<PushSendResult>> executeDispatch(
			LinkedHashSet<Long> distinctUserIds,
			WebPushPayload payload,
			OffsetDateTime effectiveTime
	) {
		List<User> recipients = userRepository.findAllById(distinctUserIds);
		if (recipients.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		NotificationType notificationType = NotificationType.fromCode(
				payload.data() != null ? payload.data().get("type") : null
		).orElse(null);

		List<User> eligibleRecipients = recipients.stream()
				.filter(User::isPushEnabled)
				.filter(user -> notificationType == null || user.isNotificationTypeEnabled(notificationType))
				.toList();
		if (eligibleRecipients.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		// 방해 금지 시간 여부와 무관하게 수신 허용된 알림은 인앱 알림 이력함에 정상 적재한다 (SRS.md 5.11절).
		if (notificationType != null) {
			notificationHistoryService.recordNotifications(eligibleRecipients, notificationType, payload);
		}

		List<Long> pushTargetUserIds = eligibleRecipients.stream()
				.filter(user -> !user.isInQuietHours(effectiveTime))
				.map(User::getId)
				.filter(Objects::nonNull)
				.toList();
		if (pushTargetUserIds.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		List<PushSubscription> subscriptions = pushSubscriptionRepository.findActiveEnabledByUserIds(pushTargetUserIds);
		if (subscriptions.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		List<CompletableFuture<PushSendResult>> futures = subscriptions.stream()
				.map(subscription -> CompletableFuture.supplyAsync(
						() -> webPushSender.send(subscription, payload),
						notificationExecutor
				))
				.toList();

		return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
				.thenApply(ignored -> {
					List<PushSendResult> results = futures.stream()
							.map(CompletableFuture::join)
							.toList();
					List<Long> goneSubscriptionIds = results.stream()
							.filter(result -> result.status() == PushSendStatus.GONE && result.subscriptionId() != null)
							.map(PushSendResult::subscriptionId)
							.distinct()
							.toList();
					if (!goneSubscriptionIds.isEmpty()) {
						pushSubscriptionService.deactivateSubscriptionsByIds(goneSubscriptionIds);
					}
					return results;
				});
	}

	/**
	 * 인증 사용자 본인의 활성 구독 단말에 테스트 Web Push를 즉시 발송하고 연동 상태를 진단한다 (API_SPEC.md 10.10절).
	 * 진단 전용 유형(TEST_NOTIFICATION)이므로 notification_logs에는 적재하지 않으며,
	 * 방해 금지 시간대(quietHoursActive=true)여도 사용자 명시 테스트 요청이므로 즉시 발송한다.
	 */
	public NotificationTestResponse sendTestNotification(Long userId) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		boolean vapidEnabled = webPushProperties != null && webPushProperties.enabled();
		boolean pushEnabled = user.isPushEnabled();
		boolean quietHoursActive = user.isInQuietHours(now);

		List<PushSubscription> activeSubscriptions = pushSubscriptionRepository.findByUserIdAndActiveTrue(userId);
		int activeSubscriptionCount = activeSubscriptions != null ? activeSubscriptions.size() : 0;

		if (!pushEnabled || activeSubscriptionCount == 0) {
			return new NotificationTestResponse(
					vapidEnabled,
					pushEnabled,
					quietHoursActive,
					activeSubscriptionCount,
					0,
					0,
					0
			);
		}

		WebPushPayload payload = new WebPushPayload(
				TEST_NOTIFICATION_TITLE,
				TEST_NOTIFICATION_BODY,
				TEST_NOTIFICATION_URL,
				TEST_NOTIFICATION_TAG,
				Map.of("type", TEST_NOTIFICATION_TYPE)
		);

		List<CompletableFuture<PushSendResult>> futures = activeSubscriptions.stream()
				.map(subscription -> CompletableFuture.supplyAsync(
						() -> sendSafely(subscription, payload),
						notificationExecutor
				))
				.toList();

		long timeoutMs = webPushProperties != null
				? webPushProperties.awaitDispatchTimeoutMs()
				: WebPushProperties.DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS;
		try {
			CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
					.get(timeoutMs, TimeUnit.MILLISECONDS);
		} catch (TimeoutException ex) {
			log.warn("테스트 Web Push 발송 대기가 제한 시간({}ms)을 초과했습니다. userId={}", timeoutMs, userId);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			log.warn("테스트 Web Push 발송 대기 중 인터럽트가 발생했습니다. userId={}", userId, ex);
		} catch (ExecutionException ex) {
			log.warn("테스트 Web Push 발송 처리 중 오류가 발생했습니다. userId={}", userId, ex);
		}

		int sentCount = 0;
		int failedCount = 0;
		int goneCount = 0;
		List<Long> goneSubscriptionIds = new ArrayList<>();

		for (CompletableFuture<PushSendResult> future : futures) {
			if (!future.isDone() || future.isCompletedExceptionally()) {
				failedCount++;
				continue;
			}
			PushSendResult result = future.join();
			if (result == null) {
				failedCount++;
				continue;
			}
			switch (result.status()) {
				case SUCCESS -> sentCount++;
				case GONE -> {
					goneCount++;
					if (result.subscriptionId() != null) {
						goneSubscriptionIds.add(result.subscriptionId());
					}
				}
				case FAILED -> failedCount++;
			}
		}

		if (!goneSubscriptionIds.isEmpty()) {
			pushSubscriptionService.deactivateSubscriptionsByIds(
					goneSubscriptionIds.stream().distinct().toList()
			);
		}

		return new NotificationTestResponse(
				vapidEnabled,
				pushEnabled,
				quietHoursActive,
				activeSubscriptionCount,
				sentCount,
				failedCount,
				goneCount
		);
	}

	private PushSendResult sendSafely(PushSubscription subscription, WebPushPayload payload) {
		try {
			return webPushSender.send(subscription, payload);
		} catch (RuntimeException ex) {
			log.warn("테스트 Web Push 단건 발송 중 예외가 발생했습니다. subscriptionId={}", subscription.getId(), ex);
			return PushSendResult.failed(subscription, 0, ex.getMessage());
		}
	}
}
