package com.yakieum.domain.notification.config;

import java.time.Clock;
import java.time.ZoneId;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 알림 도메인의 Java 25 Virtual Thread 기반 비동기 발송 실행기, 기준 시계({@link Clock}) 및
 * {@link WebPushProperties} 프로퍼티 바인딩을 구성한다.
 */
@Configuration
@EnableConfigurationProperties(WebPushProperties.class)
public class NotificationConfig {

	// 방해 금지 시간 기본 폴백, 읽음 시각 기록 및 스케줄러 배치 기준 시각 산출에 사용하는 KST 타임존이다.
	private static final ZoneId KST_ZONE = ZoneId.of("Asia/Seoul");

	/**
	 * 대량의 외부 Push 서비스 HTTP I/O를 요청당 Virtual Thread로 병렬 처리하는 실행기를 등록한다.
	 * {@code destroyMethod = "close"}를 지정해 애플리케이션 Graceful Shutdown 시 진행 중인
	 * 비동기 알림 발송 작업이 마무리될 때까지 종료를 대기한다.
	 *
	 * @return Virtual Thread 기반 비동기 알림 발송용 {@link ExecutorService}
	 */
	@Bean(name = "notificationExecutor", destroyMethod = "close")
	public ExecutorService notificationExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

	/**
	 * 알림 방해 금지 시간 판정, 읽음 시각 기록 및 내부 스케줄러 기준 시각 산출에 사용하는
	 * 기본 KST({@code Asia/Seoul}) 시계 빈을 등록한다.
	 * 테스트 환경에서 고정 시계로 대체할 수 있도록 시스템 시계를 빈으로 분리한다.
	 *
	 * @return KST 기준 시스템 {@link Clock}
	 */
	@Bean(name = "notificationClock")
	public Clock notificationClock() {
		return Clock.system(KST_ZONE);
	}
}
