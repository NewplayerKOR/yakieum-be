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
 * 외부 트랜잭션이 커밋 후 DB 커넥션을 HikariCP 풀에 완전히 반납한 뒤에만
 * 비동기 Web Push·인앱 알림 이력 적재 완료를 {@code awaitDispatchTimeoutMs} 범위 내에서 대기하는 AOP Advisor.
 *
 * <p>{@code AFTER_COMMIT} 내부에서 커넥션을 점유한 채 {@code REQUIRES_NEW} 작업을 대기할 때 발생하는
 * {@code HikariCP(pool=5)} Self-Deadlock을 해소하면서 Cloud Run 응답 전 발송 완료 보장을 유지한다.
 */
@Slf4j
@Component
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
public class WebPushDispatchAwaitAdvisor extends AbstractPointcutAdvisor {

	private static final int ADVISOR_ORDER = Ordered.LOWEST_PRECEDENCE - 10;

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
			if (TransactionSynchronizationManager.isActualTransactionActive()
					|| WebPushDispatchAwaitContext.isActive()) {
				return invocation.proceed();
			}

			WebPushDispatchAwaitContext.open();
			try {
				return invocation.proceed();
			} finally {
				List<CompletableFuture<List<PushSendResult>>> pendingFutures =
						WebPushDispatchAwaitContext.closeAndDrain();
				awaitDispatches(pendingFutures);
			}
		}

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
