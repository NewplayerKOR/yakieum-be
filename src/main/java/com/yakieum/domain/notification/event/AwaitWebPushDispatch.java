package com.yakieum.domain.notification.event;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 트랜잭션 커밋 및 DB 커넥션 반납이 완료된 이후,
 * 해당 트랜잭션에서 발행된 비동기 Web Push·인앱 알림 작업 완료를
 * 제한 시간(awaitDispatchTimeoutMs) 동안 대기하도록 지정하는 어노테이션.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AwaitWebPushDispatch {
}
