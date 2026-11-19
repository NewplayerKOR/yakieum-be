package com.phillog.domain.medication.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 처방전·약봉투 OCR 어댑터 연동 프로퍼티 (SRS.md 5.14절).
 */
@ConfigurationProperties(prefix = "phillog.ocr")
public record PrescriptionOcrProperties(
		Boolean enabled,
		String providerName,
		String endpointUrl,
		String apiKey,
		int connectTimeoutMs,
		int readTimeoutMs
) {

	public boolean isEnabled() {
		return Boolean.TRUE.equals(enabled);
	}

	public String resolvedProviderName() {
		return (providerName != null && !providerName.isBlank())
				? providerName.trim()
				: "EXTERNAL_VISION";
	}

	public int resolvedConnectTimeoutMs() {
		return connectTimeoutMs > 0 ? connectTimeoutMs : 3000;
	}

	public int resolvedReadTimeoutMs() {
		return readTimeoutMs > 0 ? readTimeoutMs : 10000;
	}
}
