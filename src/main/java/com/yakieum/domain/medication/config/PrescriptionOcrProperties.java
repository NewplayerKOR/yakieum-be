package com.yakieum.domain.medication.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 처방전·약봉투 OCR 멀티 프로바이더(mock | gemini | openai | custom) 연동 프로퍼티 (SRS.md 5.14절).
 */
@ConfigurationProperties(prefix = "yakieum.ocr")
public record PrescriptionOcrProperties(
		String provider,
		Boolean enabled,
		String providerName,
		String endpointUrl,
		String apiKey,
		int connectTimeoutMs,
		int readTimeoutMs,
		String geminiBaseUrl,
		String geminiModel,
		String openaiBaseUrl,
		String openaiModel
) {

	public static final String PROVIDER_MOCK = "mock";
	public static final String PROVIDER_GEMINI = "gemini";
	public static final String PROVIDER_OPENAI = "openai";
	public static final String PROVIDER_CUSTOM = "custom";

	public boolean isEnabled() {
		return Boolean.TRUE.equals(enabled);
	}

	/**
	 * 활성 OCR 프로바이더를 정규화해 반환한다.
	 * {@code provider} 미지정 시 하위 호환을 위해 {@code enabled=true}면 {@code custom}, 그 외에는 {@code mock}을 사용한다.
	 */
	public String resolveProvider() {
		if (provider != null && !provider.isBlank()) {
			return provider.trim().toLowerCase(Locale.ROOT);
		}
		return isEnabled() ? PROVIDER_CUSTOM : PROVIDER_MOCK;
	}

	public String resolvedProviderName() {
		return (providerName != null && !providerName.isBlank())
				? providerName.trim()
				: "EXTERNAL_VISION";
	}

	public int resolvedConnectTimeoutMs() {
		return connectTimeoutMs > 0 ? connectTimeoutMs : 5000;
	}

	public int resolvedReadTimeoutMs() {
		return readTimeoutMs > 0 ? readTimeoutMs : 20000;
	}

	public String resolvedGeminiBaseUrl() {
		return (geminiBaseUrl != null && !geminiBaseUrl.isBlank())
				? trimTrailingSlash(geminiBaseUrl)
				: "https://generativelanguage.googleapis.com";
	}

	public String resolvedGeminiModel() {
		return (geminiModel != null && !geminiModel.isBlank())
				? geminiModel.trim()
				: "gemini-2.5-flash";
	}

	public String resolvedOpenaiBaseUrl() {
		return (openaiBaseUrl != null && !openaiBaseUrl.isBlank())
				? trimTrailingSlash(openaiBaseUrl)
				: "https://api.openai.com/v1";
	}

	public String resolvedOpenaiModel() {
		return (openaiModel != null && !openaiModel.isBlank())
				? openaiModel.trim()
				: "gpt-4o-mini";
	}

	private static String trimTrailingSlash(String url) {
		String trimmed = url.trim();
		return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
	}
}
