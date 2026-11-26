package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.config.WebPushProperties;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.service.WebPushNotificationService;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 트랜잭션 커밋 완료(AFTER_COMMIT) 이후에만 비동기 Web Push 발송 및 인앱 이력 적재를 수행하는 이벤트 리스너.
 * Cloud Run 서버리스 환경의 응답 종료 직후 CPU 동결로 Push 전송이 중단되지 않도록
 * 제한 시간(awaitDispatchTimeoutMs) 내에 Virtual Threads 병렬 발송 완료를 대기하며 예외를 격리한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebPushEventListener {

	private final WebPushNotificationService webPushNotificationService;
	private final WebPushProperties webPushProperties;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onWebPushDispatch(WebPushDispatchEvent event) {
		if (event == null || event.targetUserIds().isEmpty() || event.payload() == null) {
			return;
		}
		long timeoutMs = webPushProperties != null
				? webPushProperties.awaitDispatchTimeoutMs()
				: WebPushProperties.DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS;
		try {
			CompletableFuture<List<PushSendResult>> dispatchFuture = event.referenceTime() != null
					? webPushNotificationService.sendToUsersAsync(
							event.targetUserIds(),
							event.payload(),
							event.referenceTime()
					)
					: webPushNotificationService.sendToUsersAsync(
							event.targetUserIds(),
							event.payload()
					);
			if (dispatchFuture != null) {
				dispatchFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
			}
		} catch (TimeoutException e) {
			log.warn(
					"트랜잭션 커밋 후 Web Push 발송 대기가 제한 시간({}ms)을 초과했습니다. targetUsers={}",
					timeoutMs,
					event.targetUserIds().size()
			);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			log.warn("트랜잭션 커밋 후 Web Push 발송 대기 중 인터럽트가 발생했습니다.", e);
		} catch (ExecutionException e) {
			log.error("트랜잭션 커밋 후 Web Push 비동기 발송 처리 중 오류가 발생했습니다: {}", e.getMessage(), e);
		} catch (RuntimeException e) {
			log.error("트랜잭션 커밋 후 Web Push 발송 처리 중 오류가 발생했습니다: {}", e.getMessage(), e);
		}
	}
}
