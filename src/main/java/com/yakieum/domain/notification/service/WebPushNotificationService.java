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
 * Java 25 Virtual Threads 기반 비동기 Web Push 알림 발송, 사용자별 알림 수신 선호도·방해 금지 시간 판정,
 * 인앱 알림 이력 적재 및 테스트 알림 즉시 진단을 담당하는 핵심 서비스이다.
 *
 * <p>비동기 발송 메서드({@link #sendToUsersAsync})는 사용자 조회, 독립 트랜잭션({@code REQUIRES_NEW}) 인앱 이력 적재,
 * 활성 구독 조회, 단말별 병렬 Push 발송 및 만료({@code 404/410 GONE}) 구독 비활성화까지 모든 DB·네트워크 작업을
 * {@code notificationExecutor}(Virtual Thread) 내부로 이관한다.
 * 이를 통해 {@code AFTER_COMMIT} 리스너 호출 스레드의 DB 커넥션 추가 점유를 {@code 0}으로 유지해
 * 소형 HikariCP 풀({@code pool=5})에서의 Self-Deadlock을 구조적으로 차단한다.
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
	 * 여러 회원의 활성 구독 단말에 현재 시각 기준으로 병렬 비동기 발송하고 만료({@code GONE}) 구독을 정리한다.
	 */
	public CompletableFuture<List<PushSendResult>> sendToUsersAsync(
			Collection<Long> userIds,
			WebPushPayload payload
	) {
		return sendToUsersAsync(userIds, payload, OffsetDateTime.now(notificationClock));
	}

	/**
	 * 여러 회원의 알림 수신 설정({@code pushEnabled}, 유형별 토글, 방해 금지 시간)을 평가해
	 * 인앱 알림 이력을 적재하고, 비방해금지 시간대 대상의 활성 구독 단말에 Virtual Threads로 비동기 발송한다.
	 *
	 * <p>호출 스레드에서는 입력 정규화만 수행하고 모든 DB 조회·이력 적재·외부 Push 발송을
	 * {@code CompletableFuture.supplyAsync(..., notificationExecutor)}로 넘긴 뒤 {@code thenCompose}로
	 * 단일 Future로 평탄화한다. 덕분에 호출 스레드가 외부 트랜잭션 커넥션을 보유 중이더라도 즉시 반환할 수 있다.
	 *
	 * @param userIds 수신 대상 회원 ID 컬렉션(중복과 {@code null}은 내부에서 제거한다)
	 * @param payload 전송할 Web Push 및 인앱 알림 페이로드
	 * @param referenceTime 방해 금지 시간 판정 기준 시각({@code null}이면 {@code notificationClock} 현재 시각을 사용한다)
	 * @return 모든 단말 발송 및 만료 구독 비활성화 완료 후 결과 목록을 반환하는 비동기 Future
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
		// DB 조회·이력 적재 단계와 단말별 병렬 발송 Future를 하나의 완료 시점으로 묶기 위해 thenCompose로 합성한다.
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
		// 1단계: 대상 회원을 일괄 조회하고 전체 수신(pushEnabled) 및 알림 유형별 토글로 수신 적격자를 선별한다.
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

		// 2단계: 방해 금지 시간 여부와 무관하게 수신 허용된 알림은 독립 트랜잭션(REQUIRES_NEW)으로 인앱 알림 이력함에 적재한다 (SRS.md 5.11절).
		if (notificationType != null) {
			notificationHistoryService.recordNotifications(eligibleRecipients, notificationType, payload);
		}

		// 3단계: 방해 금지 시간대(quietHours)에 해당하지 않는 대상의 활성 구독 단말을 일괄 조회한다.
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

		// 4단계: 단말별 Web Push 발송을 Virtual Thread로 병렬 실행하고, HTTP 404/410(GONE) 만료 구독을 일괄 비활성화한다.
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
	 *
	 * <p>진단 전용 유형({@code TEST_NOTIFICATION})이므로 인앱 이력({@code notification_logs})에는 적재하지 않는다.
	 * 방해 금지 시간대({@code quietHoursActive=true})여도 사용자가 직접 요청한 테스트이므로 차단하지 않고 발송하며,
	 * 대신 응답 필드로 방해 금지 활성 여부를 함께 반환해 설정 진단을 돕는다.
	 *
	 * @param userId 테스트 알림을 요청한 인증 회원 ID
	 * @return VAPID 활성 여부, 사용자 알림 설정, 구독 수 및 단말별 발송 결과 집계 응답
	 * @throws BusinessException 회원이 존재하지 않으면 {@link ErrorCode#USER_NOT_FOUND}를 발생시킨다.
	 */
	public NotificationTestResponse sendTestNotification(Long userId) {
		// 1단계: 사용자 설정과 활성 구독 현황을 조회하고, 전체 Push 비활성 또는 구독 없음 상태이면 진단 정보만 즉시 반환한다.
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

		// 2단계: 모든 활성 구독 단말에 테스트 Web Push를 Virtual Thread로 병렬 발송하고 제한 시간 내에 완료를 대기한다.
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

		// 3단계: 단말별 결과를 집계하고(타임아웃 미완료·예외 Future는 실패로 계상) 404/410 만료 구독을 일괄 비활성화한다.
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

	// 단건 발송의 예기치 않은 런타임 예외가 나머지 단말 결과 집계를 중단시키지 않도록 FAILED 결과로 흡수한다.
	private PushSendResult sendSafely(PushSubscription subscription, WebPushPayload payload) {
		try {
			return webPushSender.send(subscription, payload);
		} catch (RuntimeException ex) {
			log.warn("테스트 Web Push 단건 발송 중 예외가 발생했습니다. subscriptionId={}", subscription.getId(), ex);
			return PushSendResult.failed(subscription, 0, ex.getMessage());
		}
	}
}
