package com.yakieum.domain.drug.client;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * 식약처 낱알식별정보 OpenAPI({@code MdcinGrnIdntfcInfoService03}) 실연동 및
 * 로컬 낱알 카탈로그 주기적 동기화 설정({@code mfds.pill-identification.*})을 바인딩하는 프로퍼티 레코드이다.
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

	// 공공데이터포털 과부하·타임아웃 방지를 위해 동기화 페이지 크기(최대 100)와 동시성(최대 32)에 상한을 둔다.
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
	 * 동기화 옵션 도입 이전의 기존 6-인자 호출부와 테스트를 위한 하위 호환 생성자 오버로드이다.
	 * 동기화 설정은 활성({@code true}) 및 클래스 기본 상수값으로 초기화한다.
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

	/**
	 * 외부 실연동 활성화 여부를 반환한다.
	 * 키 미설정 환경에서 Mock 폴백이 안전하게 동작하도록 {@code null}이면 {@code false}를 기본값으로 적용한다.
	 */
	public boolean isEnabled() {
		return Boolean.TRUE.equals(enabled);
	}

	/**
	 * 유효한 캐시 유지 시간(시간 단위)을 반환하며, 0 이하이면 기본값({@value #DEFAULT_CACHE_TTL_HOURS}시간)을 적용한다.
	 */
	public long resolvedCacheTtlHours() {
		return cacheTtlHours > 0 ? cacheTtlHours : DEFAULT_CACHE_TTL_HOURS;
	}

	/**
	 * 로컬 카탈로그 동기화 활성화 여부를 반환한다.
	 * 명시적으로 {@code false}가 지정되지 않은 경우({@code null} 포함) 기본값 {@code true}를 적용한다.
	 */
	public boolean isSyncEnabled() {
		return !Boolean.FALSE.equals(syncEnabled);
	}

	/**
	 * 애플리케이션 기동 직후 카탈로그 동기화 실행 여부를 반환한다.
	 * 명시적으로 {@code false}가 지정되지 않은 경우({@code null} 포함) 기본값 {@code true}를 적용한다.
	 */
	public boolean isSyncOnStartup() {
		return !Boolean.FALSE.equals(syncOnStartup);
	}

	/**
	 * 동기화 페이지당 요청 건수를 반환한다.
	 * 0 이하이면 기본값({@value #DEFAULT_SYNC_PAGE_SIZE})을 적용하고, 최대 {@value #MAX_SYNC_PAGE_SIZE}건으로 제한한다.
	 */
	public int resolvedSyncPageSize() {
		if (syncPageSize <= 0) {
			return DEFAULT_SYNC_PAGE_SIZE;
		}
		return Math.min(syncPageSize, MAX_SYNC_PAGE_SIZE);
	}

	/**
	 * 동기화 병렬 호출 동시성 수를 반환한다.
	 * 0 이하이면 기본값({@value #DEFAULT_SYNC_CONCURRENCY})을 적용하고, 최대 {@value #MAX_SYNC_CONCURRENCY}개로 제한한다.
	 */
	public int resolvedSyncConcurrency() {
		if (syncConcurrency <= 0) {
			return DEFAULT_SYNC_CONCURRENCY;
		}
		return Math.min(syncConcurrency, MAX_SYNC_CONCURRENCY);
	}

	/**
	 * 동기화 전용 읽기 타임아웃(밀리초)을 반환하며, 0 이하이면 기본값({@value #DEFAULT_SYNC_READ_TIMEOUT_MS}ms)을 적용한다.
	 */
	public int resolvedSyncReadTimeoutMs() {
		return syncReadTimeoutMs > 0 ? syncReadTimeoutMs : DEFAULT_SYNC_READ_TIMEOUT_MS;
	}
}
