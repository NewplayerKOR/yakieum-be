package com.phillog.domain.medication.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.phillog.domain.medication.client.ExternalVisionOcrClient;
import com.phillog.domain.medication.client.GeminiVisionOcrClient;
import com.phillog.domain.medication.client.MockPrescriptionOcrClient;
import com.phillog.domain.medication.client.OpenAiVisionOcrClient;
import com.phillog.domain.medication.client.PrescriptionOcrClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * PrescriptionOcrConfig 멀티 프로바이더(mock | gemini | openai | custom) 전환 단위 테스트.
 */
class PrescriptionOcrConfigTest {

	private final PrescriptionOcrConfig config = new PrescriptionOcrConfig();
	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Test
	@DisplayName("OCR_PROVIDER 값에 따라 해당 어댑터 구현체를 단일 빈으로 선택한다")
	void selectsAdapterByProviderProperty() {
		PrescriptionOcrClient mockClient = config.prescriptionOcrClient(
				props("mock", false), jsonMapper
		);
		PrescriptionOcrClient geminiClient = config.prescriptionOcrClient(
				props("gemini", false), jsonMapper
		);
		PrescriptionOcrClient openaiClient = config.prescriptionOcrClient(
				props("OPENAI", false), jsonMapper
		);
		PrescriptionOcrClient customClient = config.prescriptionOcrClient(
				props("custom", false), jsonMapper
		);

		assertThat(mockClient).isInstanceOf(MockPrescriptionOcrClient.class);
		assertThat(geminiClient).isInstanceOf(GeminiVisionOcrClient.class);
		assertThat(openaiClient).isInstanceOf(OpenAiVisionOcrClient.class);
		assertThat(customClient).isInstanceOf(ExternalVisionOcrClient.class);
	}

	@Test
	@DisplayName("provider 미지정 시 enabled=true면 custom, false면 mock으로 하위 호환 폴백한다")
	void fallsBackGracefullyForLegacyEnabledProperty() {
		PrescriptionOcrClient legacyEnabled = config.prescriptionOcrClient(
				props("", true), jsonMapper
		);
		PrescriptionOcrClient legacyDisabled = config.prescriptionOcrClient(
				props(null, false), jsonMapper
		);

		assertThat(legacyEnabled).isInstanceOf(ExternalVisionOcrClient.class);
		assertThat(legacyDisabled).isInstanceOf(MockPrescriptionOcrClient.class);
	}

	private PrescriptionOcrProperties props(String provider, boolean enabled) {
		return new PrescriptionOcrProperties(
				provider, enabled, "EXTERNAL_VISION", "https://custom.example.test", "key",
				5000, 20000, "https://generativelanguage.googleapis.com", "gemini-2.5-flash",
				"https://api.openai.com/v1", "gpt-4o-mini"
		);
	}
}
