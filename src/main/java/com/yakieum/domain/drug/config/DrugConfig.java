package com.yakieum.domain.drug.config;

import com.yakieum.domain.drug.client.MfdsPillIdentificationProperties;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 의약품 SWR 백그라운드 비동기 갱신용 Virtual Threads ExecutorService와 Graceful Shutdown을 구성한다.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties({DrugSwrProperties.class, MfdsPillIdentificationProperties.class})
public class DrugConfig {

	private final DrugSwrProperties drugSwrProperties;
	private volatile ExecutorService managedSwrExecutor;

	/**
	 * 만료된 의약품·DUR 캐시의 SWR 백그라운드 갱신 작업을 실행하는 Virtual Threads Executor를 등록한다.
	 *
	 * <p>Java 19+에서 {@link ExecutorService}가 {@link AutoCloseable}을 구현하므로, 기본 destroy 메서드를
	 * 그대로 두면 종료 시 미완료 작업을 무기한 대기한다. 이를 막기 위해 {@code destroyMethod = ""}로 기본 종료를
	 * 비활성화하고 {@link #shutdownDrugSwrExecutor()}에서 유한 Graceful Shutdown을 수행한다.
	 */
	@Bean(name = "drugSwrExecutor", destroyMethod = "")
	public ExecutorService drugSwrExecutor() {
		ThreadFactory threadFactory = Thread.ofVirtual()
				.name("drug-swr-", 0)
				.factory();
		ExecutorService executor = Executors.newThreadPerTaskExecutor(threadFactory);
		this.managedSwrExecutor = executor;
		return executor;
	}

	/**
	 * 애플리케이션 종료 시 진행 중인 SWR 백그라운드 갱신 작업을 설정된 대기 시간만큼 기다린 뒤 정리한다.
	 * 대기 시간을 초과하거나 인터럽트가 발생하면 미완료 작업을 즉시 중단하여 컨테이너 종료 지연을 방지한다.
	 */
	@PreDestroy
	void shutdownDrugSwrExecutor() {
		ExecutorService executor = this.managedSwrExecutor;
		if (executor == null || executor.isTerminated()) {
			return;
		}
		long awaitSeconds = drugSwrProperties.shutdownAwaitSeconds();
		executor.shutdown();
		try {
			if (!executor.awaitTermination(awaitSeconds, TimeUnit.SECONDS)) {
				log.warn("drugSwrExecutor Graceful Shutdown 대기 시간({}초) 초과로 미완료 SWR 작업을 강제 종료합니다.", awaitSeconds);
				executor.shutdownNow();
			}
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			executor.shutdownNow();
		}
	}
}
