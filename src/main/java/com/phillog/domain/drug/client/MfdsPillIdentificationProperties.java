package com.phillog.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * 식약처 낱알식별정보 OpenAPI(MdcinGrnIdntfcInfoService03) 연동 및 로컬 카탈로그 동기화 프로퍼티.
 */
@ConfigurationProperties(prefix = "mfds.pill-identification")
public record MfdsPillIdentificationProperties(
		Boolean enabled,
		String baseUrl,
		String serviceKey,
		int connectTimeoutMs,
		int readTimeoutMs,
		long cacheTtlHours,
		Boolean syncEnabled,
		Boolean syncOnStartup,
		String syncCron,
		int syncPageSize,
		int syncConcurrency,
		int syncReadTimeoutMs
) {

	public static final long DEFAULT_CACHE_TTL_HOURS = 6L;
	public static final int DEFAULT_SYNC_PAGE_SIZE = 100;
	public static final int MAX_SYNC_PAGE_SIZE = 100;
	public static final int DEFAULT_SYNC_CONCURRENCY = 8;
	public static final int MAX_SYNC_CONCURRENCY = 32;
	public static final int DEFAULT_SYNC_READ_TIMEOUT_MS = 10_000;
	public static final String DEFAULT_SYNC_CRON = "0 0 4 * * *";

	@ConstructorBinding
	public MfdsPillIdentificationProperties {
	}

	/**
	 * 기존 6-인자 생성자 하위 호환 오버로드.
	 */
	public MfdsPillIdentificationProperties(
			Boolean enabled,
			String baseUrl,
			String serviceKey,
			int connectTimeoutMs,
			int readTimeoutMs,
			long cacheTtlHours
	) {
		this(
				enabled,
				baseUrl,
				serviceKey,
				connectTimeoutMs,
				readTimeoutMs,
				cacheTtlHours,
				Boolean.TRUE,
				Boolean.TRUE,
				DEFAULT_SYNC_CRON,
				DEFAULT_SYNC_PAGE_SIZE,
				DEFAULT_SYNC_CONCURRENCY,
				DEFAULT_SYNC_READ_TIMEOUT_MS
		);
	}

	public boolean isEnabled() {
		return Boolean.TRUE.equals(enabled);
	}

	public long resolvedCacheTtlHours() {
		return cacheTtlHours > 0 ? cacheTtlHours : DEFAULT_CACHE_TTL_HOURS;
	}

	public boolean isSyncEnabled() {
		return !Boolean.FALSE.equals(syncEnabled);
	}

	public boolean isSyncOnStartup() {
		return !Boolean.FALSE.equals(syncOnStartup);
	}

	public int resolvedSyncPageSize() {
		if (syncPageSize <= 0) {
			return DEFAULT_SYNC_PAGE_SIZE;
		}
		return Math.min(syncPageSize, MAX_SYNC_PAGE_SIZE);
	}

	public int resolvedSyncConcurrency() {
		if (syncConcurrency <= 0) {
			return DEFAULT_SYNC_CONCURRENCY;
		}
		return Math.min(syncConcurrency, MAX_SYNC_CONCURRENCY);
	}

	public int resolvedSyncReadTimeoutMs() {
		return syncReadTimeoutMs > 0 ? syncReadTimeoutMs : DEFAULT_SYNC_READ_TIMEOUT_MS;
	}
}
