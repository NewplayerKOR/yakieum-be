package com.phillog.domain.notification.config;

import java.time.Clock;
import java.time.ZoneId;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Java 25 Virtual Threads 기반 비동기 알림 발송 Executor, 알림 시계(Clock) 및 Web Push 설정.
 */
@Configuration
@EnableConfigurationProperties(WebPushProperties.class)
public class NotificationConfig {

	private static final ZoneId KST_ZONE = ZoneId.of("Asia/Seoul");

	/**
	 * 대량의 Web Push I/O 작업을 가상 스레드 단위로 병렬 처리하는 Executor.
	 */
	@Bean(name = "notificationExecutor", destroyMethod = "close")
	public ExecutorService notificationExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

	/**
	 * 알림 방해 금지 시간 판정 및 읽음 시각 기록에 사용하는 기본 KST 시계 빈.
	 */
	@Bean(name = "notificationClock")
	public Clock notificationClock() {
		return Clock.system(KST_ZONE);
	}
}
