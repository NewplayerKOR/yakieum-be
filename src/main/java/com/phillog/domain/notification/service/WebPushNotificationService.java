package com.phillog.domain.notification.service;

import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.PushSendStatus;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Java 25 Virtual Threads 기반 비동기 Web Push 알림 발송 서비스.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebPushNotificationService {

	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final WebPushSender webPushSender;

	@Qualifier("notificationExecutor")
	private final ExecutorService notificationExecutor;

	/**
	 * 단일 회원의 활성 구독 단말에 비동기로 알림을 발송한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUserAsync(Long userId, WebPushPayload payload) {
		if (userId == null) {
			return CompletableFuture.completedFuture(List.of());
		}
		return sendToUsersAsync(List.of(userId), payload);
	}

	/**
	 * 여러 회원의 활성 구독 단말에 Virtual Threads를 이용해 병렬 비동기 발송하고 만료(GONE) 구독을 정리한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUsersAsync(Collection<Long> userIds, WebPushPayload payload) {
		if (userIds == null || userIds.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		List<PushSubscription> subscriptions = pushSubscriptionRepository.findActiveEnabledByUserIds(userIds);
		if (subscriptions.isEmpty()) {
			return CompletableFuture.completedFuture(List.of());
		}

		Map<Long, PushSubscription> subscriptionMap = subscriptions.stream()
				.filter(sub -> sub.getId() != null)
				.collect(Collectors.toMap(PushSubscription::getId, Function.identity(), (a, b) -> a));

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
					deactivateExpiredSubscriptions(results, subscriptionMap);
					return results;
				});
	}

	@Transactional
	protected void deactivateExpiredSubscriptions(
			List<PushSendResult> results,
			Map<Long, PushSubscription> subscriptionMap
	) {
		List<PushSubscription> goneSubscriptions = results.stream()
				.filter(result -> result.status() == PushSendStatus.GONE && result.subscriptionId() != null)
				.map(result -> subscriptionMap.get(result.subscriptionId()))
				.filter(sub -> sub != null && sub.isActive())
				.toList();

		if (!goneSubscriptions.isEmpty()) {
			goneSubscriptions.forEach(PushSubscription::deactivate);
			pushSubscriptionRepository.saveAll(goneSubscriptions);
			log.info("만료된 Push 구독 {}건을 비활성화했습니다.", goneSubscriptions.size());
		}
	}
}
