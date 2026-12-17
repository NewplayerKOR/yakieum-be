package com.yakieum.domain.notification.event;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 트랜잭션 커밋 및 JDBC 커넥션 반납이 완료된 이후, 해당 트랜잭션에서 발행된 비동기 Web Push와
 * 인앱 알림 이력 적재 작업의 완료를 제한 시간({@code awaitDispatchTimeoutMs}) 동안 대기하도록 지정하는 어노테이션이다.
 *
 * <p>{@link WebPushDispatchAwaitAdvisor}가 {@code @Transactional} 바깥 계층에서 이 어노테이션을 가로채
 * HikariCP 커넥션 반납 이후에만 완료를 대기함으로써 커넥션 풀 Self-Deadlock을 회피하고,
 * Cloud Run 서버리스 환경에서 HTTP 응답 반환 직후 CPU 동결로 비동기 발송이 중단되는 문제를 방지한다.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AwaitWebPushDispatch {
}
