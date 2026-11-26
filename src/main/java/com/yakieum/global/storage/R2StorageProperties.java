package com.yakieum.global.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cloudflare R2 오브젝트 스토리지 연동 설정 프로퍼티 (SRS.md 5.19절).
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
