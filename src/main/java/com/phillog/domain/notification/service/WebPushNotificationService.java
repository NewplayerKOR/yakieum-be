package com.phillog.domain.notification.service;

import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.PushSendStatus;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Java 25 Virtual Threads 기반 비동기 Web Push 알림 발송, 알림 세부 설정·방해 금지 시간 판정 및 인앱 이력 적재 서비스.
 */
@Slf4j
@Service
public class WebPushNotificationService {

	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final PushSubscriptionService pushSubscriptionService;
	private final UserRepository userRepository;
	private final NotificationHistoryService notificationHistoryService;
	private final WebPushSender webPushSender;
	private final ExecutorService notificationExecutor;
	private final Clock notificationClock;

	public WebPushNotificationService(
			PushSubscriptionRepository pushSubscriptionRepository,
			PushSubscriptionService pushSubscriptionService,
			UserRepository userRepository,
			NotificationHistoryService notificationHistoryService,
			WebPushSender webPushSender,
			@Qualifier("notificationExecutor") ExecutorService notificationExecutor,
			@Qualifier("notificationClock") Clock notificationClock
	) {
		this.pushSubscriptionRepository = pushSubscriptionRepository;
		this.pushSubscriptionService = pushSubscriptionService;
		this.userRepository = userRepository;
		this.notificationHistoryService = notificationHistoryService;
		this.webPushSender = webPushSender;
		this.notificationExecutor = notificationExecutor;
		this.notificationClock = notificationClock;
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

		OffsetDateTime effectiveTime = referenceTime != null ? referenceTime : OffsetDateTime.now(notificationClock);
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
}
