package com.yakieum.domain.drug.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 의약품 캐시 Stale-While-Revalidate(SWR) 백그라운드 비동기 갱신의 동시성 상한과 Graceful Shutdown 대기 시간을 바인딩한다.
 *
 * @param maxConcurrency 백그라운드 SWR 외부 호출을 동시에 허용할 최대 작업 수(Semaphore 퍼밋 수)
 * @param shutdownAwaitSeconds 애플리케이션 종료 시 진행 중인 SWR 작업 완료를 기다릴 최대 시간(초)
 */
@ConfigurationProperties(prefix = "yakieum.drug.swr")
public record DrugSwrProperties(
		int maxConcurrency,
		long shutdownAwaitSeconds
) {

	public static final int DEFAULT_MAX_CONCURRENCY = 8;
	public static final long DEFAULT_SHUTDOWN_AWAIT_SECONDS = 20L;

	public DrugSwrProperties {
		// 0 이하 설정값이 주입되면 Semaphore 비정상 초기화나 즉시 강제 종료가 발생하므로 안전 기본값으로 보정한다.
		if (maxConcurrency <= 0) {
			maxConcurrency = DEFAULT_MAX_CONCURRENCY;
		}
		if (shutdownAwaitSeconds <= 0L) {
			shutdownAwaitSeconds = DEFAULT_SHUTDOWN_AWAIT_SECONDS;
		}
	}

	public static DrugSwrProperties defaults() {
		return new DrugSwrProperties(DEFAULT_MAX_CONCURRENCY, DEFAULT_SHUTDOWN_AWAIT_SECONDS);
	}
}
