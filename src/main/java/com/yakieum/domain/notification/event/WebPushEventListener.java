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
 * 도메인 트랜잭션 커밋 완료({@code AFTER_COMMIT}) 이후에만 비동기 Web Push 발송과 인앱 알림 이력 적재를 시작하는 이벤트 리스너이다.
 *
 * <p>Spring {@code AbstractPlatformTransactionManager}는 {@code AFTER_COMMIT} 리스너를 호출한 뒤
 * 바깥 {@code finally} 블록({@code cleanupAfterCompletion})에서 JDBC 커넥션을 HikariCP 풀에 반납한다.
 * 따라서 이 리스너 내부에서 동기 DB 접근({@code REQUIRES_NEW})이나 {@code get()} 블로킹 대기를 수행하면
 * 소형 커넥션 풀({@code pool=5})에서 커넥션 #1을 점유한 채 커넥션 #2를 기다리는 Self-Deadlock이 발생한다.
 *
 * <p>이를 방지하기 위해 리스너는 Virtual Thread 비동기 {@link CompletableFuture}만 즉시 제출하고,
 * {@link WebPushDispatchAwaitAdvisor} 스코프가 열려 있으면 Future를 {@link WebPushDispatchAwaitContext}에
 * 등록한 뒤 곧바로 반환해 커넥션 #1을 반납시킨다. 이후 트랜잭션 바깥에서 Advisor가 제한 시간
 * ({@code awaitDispatchTimeoutMs}) 내에 완료를 대기해 Self-Deadlock 회피와 Cloud Run 서버리스 요청 종료 전
 * 발송 완료 보장을 함께 달성한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebPushEventListener {

	private final WebPushNotificationService webPushNotificationService;
	private final WebPushProperties webPushProperties;

	/**
	 * 트랜잭션 커밋 후 발행된 {@link WebPushDispatchEvent}를 받아 비동기 Web Push 작업을 제출한다.
	 *
	 * <p>실행 컨텍스트에 따라 대기 전략을 3단계로 분기한다.
	 * {@link WebPushDispatchAwaitContext}가 활성이면 커넥션 반납 후 대기하도록 위임하고,
	 * 스코프 없이 트랜잭션 동기화 내부에서 실행된 경우에는 교착 방지를 위해 비동기 완료 로깅만 연결하며,
	 * 트랜잭션 동기화 밖의 직접 호출일 때만 제한 시간 동안 동기 대기한다.
	 *
	 * @param event 커밋 이후 발송할 대상 사용자·페이로드·기준 시각 정보
	 */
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
			// 외부 트랜잭션 바깥 대기 스코프가 열려 있으면 커넥션 반납 후 Advisor가 대기하도록 Future만 등록하고 즉시 반환한다.
			if (WebPushDispatchAwaitContext.registerIfActive(dispatchFuture)) {
				return;
			}
			// @AwaitWebPushDispatch 없이 트랜잭션 동기화 내부에서 실행된 경우 커넥션 풀 Self-Deadlock을 막기 위해 블로킹하지 않는다.
			if (TransactionSynchronizationManager.isSynchronizationActive()) {
				dispatchFuture.whenComplete((ignored, ex) -> {
					if (ex != null) {
						log.error("트랜잭션 커밋 후 Web Push 비동기 발송 처리 중 오류가 발생했습니다: {}", ex.getMessage(), ex);
					}
				});
				return;
			}
			// 트랜잭션 동기화가 없는 비트랜잭션 호출 경로에서는 커넥션 점유 위험이 없으므로 제한 시간 내에서 직접 대기한다.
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
