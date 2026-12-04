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
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 트랜잭션 커밋 완료(AFTER_COMMIT) 이후에만 비동기 Web Push 발송 및 인앱 이력 적재를 시작하는 이벤트 리스너.
 *
 * <p>AFTER_COMMIT 단계는 외부 트랜잭션의 JDBC 커넥션이 풀에 반납(cleanupAfterCompletion)되기 직전에 실행되므로,
 * 리스너 내부에서는 DB 접근이나 블로킹 대기 없이 Virtual Thread 비동기 작업만 즉시 제출한다.
 * {@link WebPushDispatchAwaitAdvisor} 스코프가 활성화된 경우 외부 커넥션 반납 직후
 * 제한 시간({@code awaitDispatchTimeoutMs}) 내에 완료를 대기해 Cloud Run CPU 동결 및 커넥션 풀 Self-Deadlock을 동시에 방지한다.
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
			if (dispatchFuture == null) {
				return;
			}
			// 외부 트랜잭션 바깥 대기 스코프가 열려 있으면 커넥션 반납 후 대기하도록 Future만 등록하고 즉시 반환한다.
			if (WebPushDispatchAwaitContext.registerIfActive(dispatchFuture)) {
				return;
			}
			// 대기 스코프 없이 트랜잭션 동기화 내부에서 실행된 경우 커넥션 풀 교착을 막기 위해 블로킹하지 않는다.
			if (TransactionSynchronizationManager.isSynchronizationActive()) {
				dispatchFuture.whenComplete((ignored, ex) -> {
					if (ex != null) {
						log.error("트랜잭션 커밋 후 Web Push 비동기 발송 처리 중 오류가 발생했습니다: {}", ex.getMessage(), ex);
					}
				});
				return;
			}
			dispatchFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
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
