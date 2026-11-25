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
 * 의약품 SWR 백그라운드 비동기 갱신용 Virtual Threads ExecutorService 및 Graceful Shutdown 설정.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties({DrugSwrProperties.class, MfdsPillIdentificationProperties.class})
public class DrugConfig {

	private final DrugSwrProperties drugSwrProperties;
	private volatile ExecutorService managedSwrExecutor;

	/**
	 * 만료 의약품/DUR 캐시 SWR 백그라운드 갱신 작업을 실행하는 Spring 관리 Virtual Threads Executor.
	 * 기본 AutoCloseable.close()의 무기한 대기를 방지하고 @PreDestroy에서 20초 유한 Graceful Shutdown을 수행한다.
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
