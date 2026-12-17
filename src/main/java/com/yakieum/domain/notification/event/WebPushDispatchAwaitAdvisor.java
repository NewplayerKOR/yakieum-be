package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.config.WebPushProperties;
import com.yakieum.domain.notification.dto.PushSendResult;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.aopalliance.aop.Advice;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.Pointcut;
import org.springframework.aop.support.AbstractPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * {@code @Transactional}(기본 {@link Ordered#LOWEST_PRECEDENCE}) 바깥 계층에서 실행되어,
 * 외부 트랜잭션이 커밋 후 JDBC 커넥션을 HikariCP 풀에 완전히 반납한 뒤에만
 * 비동기 Web Push 및 인앱 알림 이력 적재 완료를 {@code awaitDispatchTimeoutMs} 범위 내에서 대기하는 AOP Advisor이다.
 *
 * <p>Spring {@code AbstractPlatformTransactionManager}는 {@code AFTER_COMMIT} 리스너를 실행한 뒤
 * 바깥 {@code finally} 블록({@code cleanupAfterCompletion})에서 JDBC 커넥션을 풀에 반납한다.
 * 따라서 {@code AFTER_COMMIT} 내부에서 동기 DB 접근({@code REQUIRES_NEW})이나 비동기 완료 대기를
 * {@code get()}으로 블로킹하면 소형 커넥션 풀({@code pool=5})에서 커넥션 #1을 점유한 채 커넥션 #2를 기다리는
 * Self-Deadlock이 발생한다.
 *
 * <p>이 Advisor는 {@code Ordered.LOWEST_PRECEDENCE - 10}으로 트랜잭션 프록시 바깥을 감싸고,
 * {@code @Role(BeanDefinition.ROLE_INFRASTRUCTURE)}로 인프라 빈임을 명시해 프록시 초기화 경고를 방지한다.
 * {@link WebPushEventListener}가 {@code AFTER_COMMIT}에서 Virtual Thread 작업만 제출·등록하고 즉시 반환해
 * 커넥션 #1을 반납시킨 뒤, 이 계층이 응답 반환 직전에 완료를 대기함으로써
 * Self-Deadlock 회피와 Cloud Run 서버리스 요청 종료 전 발송 완료 보장을 동시에 달성한다.
 */
@Slf4j
@Component
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
public class WebPushDispatchAwaitAdvisor extends AbstractPointcutAdvisor {

	// 기본 @Transactional Advisor(Ordered.LOWEST_PRECEDENCE)보다 바깥쪽에서 진입·종료되도록 우선순위를 높게 둔다.
	private static final int ADVISOR_ORDER = Ordered.LOWEST_PRECEDENCE - 10;

	// 클래스 계층·인터페이스까지 포함해 메서드 단위 @AwaitWebPushDispatch 부착 지점을 탐색한다.
	private final Pointcut pointcut = new AnnotationMatchingPointcut(null, AwaitWebPushDispatch.class, true);
	private final Advice advice;

	public WebPushDispatchAwaitAdvisor(ObjectProvider<WebPushProperties> webPushPropertiesProvider) {
		setOrder(ADVISOR_ORDER);
		this.advice = new WebPushDispatchAwaitInterceptor(webPushPropertiesProvider);
	}

	@Override
	public Pointcut getPointcut() {
		return pointcut;
	}

	@Override
	public Advice getAdvice() {
		return advice;
	}

	private static final class WebPushDispatchAwaitInterceptor implements MethodInterceptor {

		private final ObjectProvider<WebPushProperties> webPushPropertiesProvider;

		private WebPushDispatchAwaitInterceptor(ObjectProvider<WebPushProperties> webPushPropertiesProvider) {
			this.webPushPropertiesProvider = webPushPropertiesProvider;
		}

		@Override
		public Object invoke(MethodInvocation invocation) throws Throwable {
			// 이미 외부 트랜잭션이 활성 중이면 이 메서드 종료 시점에 커넥션이 반납되지 않고,
			// 대기 스코프가 이미 열려 있으면 최외곽 Advisor가 수명 주기를 관리하므로 중첩 스코프를 열지 않는다.
			if (TransactionSynchronizationManager.isActualTransactionActive()
					|| WebPushDispatchAwaitContext.isActive()) {
				return invocation.proceed();
			}

			WebPushDispatchAwaitContext.open();
			try {
				return invocation.proceed();
			} finally {
				// 대기 중 예외가 발생하더라도 ThreadLocal이 잔류하지 않도록 대기 전에 먼저 컨텍스트를 비운다.
				List<CompletableFuture<List<PushSendResult>>> pendingFutures =
						WebPushDispatchAwaitContext.closeAndDrain();
				awaitDispatches(pendingFutures);
			}
		}

		/**
		 * 커넥션 반납 이후 수집된 모든 비동기 Web Push Future 완료를 제한 시간 내에서 대기한다.
		 * 도메인 트랜잭션은 이미 커밋된 상태이므로 대기 실패를 예외로 전파하지 않고 로그로 기록해 API 응답 정합성을 지킨다.
		 */
		private void awaitDispatches(List<CompletableFuture<List<PushSendResult>>> pendingFutures) {
			if (pendingFutures.isEmpty()) {
				return;
			}
			long timeoutMs = resolveTimeoutMs();
			try {
				CompletableFuture.allOf(pendingFutures.toArray(CompletableFuture[]::new))
						.get(timeoutMs, TimeUnit.MILLISECONDS);
			} catch (TimeoutException e) {
				log.warn(
						"트랜잭션 종료 후 Web Push 발송 대기가 제한 시간({}ms)을 초과했습니다. pendingEvents={}",
						timeoutMs,
						pendingFutures.size()
				);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				log.warn("트랜잭션 종료 후 Web Push 발송 대기 중 인터럽트가 발생했습니다.", e);
			} catch (ExecutionException e) {
				log.error("트랜잭션 종료 후 Web Push 비동기 발송 처리 중 오류가 발생했습니다: {}", e.getMessage(), e);
			} catch (RuntimeException e) {
				log.error("트랜잭션 종료 후 Web Push 발송 대기 중 예기치 않은 오류가 발생했습니다: {}", e.getMessage(), e);
			}
		}

		// AOP 인프라 빈 초기화 시점의 순환 참조나 테스트 컨텍스트 미등록을 피하기 위해 ObjectProvider로 지연 조회한다.
		private long resolveTimeoutMs() {
			WebPushProperties properties = webPushPropertiesProvider != null
					? webPushPropertiesProvider.getIfAvailable()
					: null;
			return properties != null
					? properties.awaitDispatchTimeoutMs()
					: WebPushProperties.DEFAULT_AWAIT_DISPATCH_TIMEOUT_MS;
		}
	}
}
