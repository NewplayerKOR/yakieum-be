package com.yakieum.domain.medication.config;

import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 처방전·약봉투 OCR 멀티 프로바이더(mock | gemini | openai | custom) 연동 프로퍼티 레코드이다 (SRS.md 5.14절).
 *
 * <p>타임아웃·기본 엔드포인트·모델명이 생략된 경우 각 {@code resolved*} 헬퍼가 안전한 운영 기본값을 제공한다.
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
	 * 활성 OCR 프로바이더를 소문자로 정규화해 반환한다.
	 *
	 * <p>{@code provider} 미지정 시 기존 {@code enabled} 플래그 기반 설정과의 하위 호환을 위해
	 * {@code enabled=true}이면 {@code custom}, 그 외에는 {@code mock}을 선택한다.
	 */
	public String resolveProvider() {
		if (provider != null && !provider.isBlank()) {
			return provider.trim().toLowerCase(Locale.ROOT);
		}
		return isEnabled() ? PROVIDER_CUSTOM : PROVIDER_MOCK;
	}

	/**
	 * 커스텀 게이트웨이 응답에 프로바이더명이 비어 있을 때 대체할 표시명을 반환한다(기본값 {@code EXTERNAL_VISION}).
	 */
	public String resolvedProviderName() {
		return (providerName != null && !providerName.isBlank())
				? providerName.trim()
				: "EXTERNAL_VISION";
	}

	/**
	 * HTTP 연결 타임아웃(ms)을 반환한다(미설정·0 이하이면 기본값 5,000ms를 적용한다).
	 */
	public int resolvedConnectTimeoutMs() {
		return connectTimeoutMs > 0 ? connectTimeoutMs : 5000;
	}

	/**
	 * HTTP 응답 대기 타임아웃(ms)을 반환한다(Vision LLM 이미지 추론 지연을 고려해 기본값 20,000ms를 적용한다).
	 */
	public int resolvedReadTimeoutMs() {
		return readTimeoutMs > 0 ? readTimeoutMs : 20000;
	}

	/**
	 * 말미 슬래시를 제거한 Gemini API 기본 URL을 반환한다.
	 */
	public String resolvedGeminiBaseUrl() {
		return (geminiBaseUrl != null && !geminiBaseUrl.isBlank())
				? trimTrailingSlash(geminiBaseUrl)
				: "https://generativelanguage.googleapis.com";
	}

	/**
	 * Gemini Vision 모델명을 반환한다(미지정 시 {@code gemini-2.5-flash}).
	 */
	public String resolvedGeminiModel() {
		return (geminiModel != null && !geminiModel.isBlank())
				? geminiModel.trim()
				: "gemini-2.5-flash";
	}

	/**
	 * 말미 슬래시를 제거한 OpenAI(또는 호환) API 기본 URL을 반환한다.
	 */
	public String resolvedOpenaiBaseUrl() {
		return (openaiBaseUrl != null && !openaiBaseUrl.isBlank())
				? trimTrailingSlash(openaiBaseUrl)
				: "https://api.openai.com/v1";
	}

	/**
	 * OpenAI Vision 모델명을 반환한다(미지정 시 {@code gpt-4o-mini}).
	 */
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
