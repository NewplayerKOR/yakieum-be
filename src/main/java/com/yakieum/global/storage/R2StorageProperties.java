package com.yakieum.global.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cloudflare R2 오브젝트 스토리지 연동 설정({@code yakieum.storage.r2.*})을 바인딩한다.
 * {@link CloudflareR2StorageClient}와 {@link MockObjectStorageClient}가 공유하며,
 * 누락되거나 비어 있는 설정값에 버킷·공개 URL·타임아웃 기본값과 슬래시 정규화를 제공한다.
 *
 * @param enabled         실제 Cloudflare R2 연동 활성화 여부 ({@code true}일 때만 실제 클라이언트를 사용한다)
 * @param accountId       Cloudflare 계정 ID ({@code endpoint} 미지정 시 기본 R2 엔드포인트 조합에 사용한다)
 * @param endpoint        명시적 S3 호환 API 엔드포인트 URL ({@code accountId}보다 우선한다)
 * @param accessKeyId     R2 S3 API Access Key ID
 * @param secretAccessKey R2 S3 API Secret Access Key
 * @param bucket          대상 R2 버킷명 (미설정 시 {@value #DEFAULT_BUCKET})
 * @param publicBaseUrl   CDN·커스텀 도메인 공개 기본 URL (미설정 시 {@value #DEFAULT_PUBLIC_BASE_URL})
 * @param connectTimeoutMs HTTP 연결 타임아웃 (밀리초, 0 이하 시 {@value #DEFAULT_CONNECT_TIMEOUT_MS}ms)
 * @param socketTimeoutMs  HTTP 소켓 읽기 타임아웃 (밀리초, 0 이하 시 {@value #DEFAULT_SOCKET_TIMEOUT_MS}ms)
 */
@ConfigurationProperties(prefix = "yakieum.storage.r2")
public record R2StorageProperties(
		Boolean enabled,
		String accountId,
		String endpoint,
		String accessKeyId,
		String secretAccessKey,
		String bucket,
		String publicBaseUrl,
		long connectTimeoutMs,
		long socketTimeoutMs
) {

	public static final String DEFAULT_BUCKET = "yakieum-media";
	public static final String DEFAULT_PUBLIC_BASE_URL = "https://media.ttagyulab.com";
	public static final long DEFAULT_CONNECT_TIMEOUT_MS = 3000L;
	public static final long DEFAULT_SOCKET_TIMEOUT_MS = 10000L;

	public boolean isEnabled() {
		return Boolean.TRUE.equals(enabled);
	}

	/**
	 * 명시적 {@code endpoint}를 우선 사용하고, 비어 있으면 {@code accountId}로 표준 R2 엔드포인트를 조합해 반환한다.
	 *
	 * @return 말미 슬래시가 제거된 R2 엔드포인트 URL (둘 다 미설정이면 빈 문자열)
	 */
	public String resolvedEndpoint() {
		if (endpoint != null && !endpoint.isBlank()) {
			return stripTrailingSlash(endpoint.trim());
		}
		if (accountId != null && !accountId.isBlank()) {
			return "https://" + accountId.trim() + ".r2.cloudflarestorage.com";
		}
		return "";
	}

	public String resolvedBucket() {
		return (bucket != null && !bucket.isBlank()) ? bucket.trim() : DEFAULT_BUCKET;
	}

	/**
	 * 객체 키 결합 시 이중 슬래시({@code //})가 생기지 않도록 말미 슬래시를 제거한 공개 기본 URL을 반환한다.
	 *
	 * @return 정규화된 공개 기본 URL
	 */
	public String resolvedPublicBaseUrl() {
		String raw = (publicBaseUrl != null && !publicBaseUrl.isBlank())
				? publicBaseUrl.trim()
				: DEFAULT_PUBLIC_BASE_URL;
		return stripTrailingSlash(raw);
	}

	public long resolvedConnectTimeoutMs() {
		return connectTimeoutMs > 0L ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
	}

	public long resolvedSocketTimeoutMs() {
		return socketTimeoutMs > 0L ? socketTimeoutMs : DEFAULT_SOCKET_TIMEOUT_MS;
	}

	private String stripTrailingSlash(String value) {
		int end = value.length();
		while (end > 0 && value.charAt(end - 1) == '/') {
			end--;
		}
		return value.substring(0, end);
	}
}
