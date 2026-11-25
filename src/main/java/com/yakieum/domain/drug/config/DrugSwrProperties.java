package com.yakieum.domain.drug.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 의약품 캐시 Stale-While-Revalidate(SWR) 백그라운드 비동기 갱신 동시성 및 Graceful Shutdown 설정.
 */
@ConfigurationProperties(prefix = "yakieum.drug.swr")
public record DrugSwrProperties(
		int maxConcurrency,
		long shutdownAwaitSeconds
) {

	public static final int DEFAULT_MAX_CONCURRENCY = 8;
	public static final long DEFAULT_SHUTDOWN_AWAIT_SECONDS = 20L;

	public DrugSwrProperties {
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
