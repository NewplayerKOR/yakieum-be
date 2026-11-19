package com.phillog.domain.medication.config;

import com.phillog.domain.medication.client.ExternalVisionOcrClient;
import com.phillog.domain.medication.client.GeminiVisionOcrClient;
import com.phillog.domain.medication.client.MockPrescriptionOcrClient;
import com.phillog.domain.medication.client.OpenAiVisionOcrClient;
import com.phillog.domain.medication.client.PrescriptionOcrClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code phillog.ocr.provider} 환경변수(mock | gemini | openai | custom)에 따라
 * 단일 {@link PrescriptionOcrClient} 구현체 빈을 선택·등록하는 설정 클래스.
 */
@Slf4j
@Configuration
public class PrescriptionOcrConfig {

	@Bean
	public PrescriptionOcrClient prescriptionOcrClient(
			PrescriptionOcrProperties properties,
			JsonMapper jsonMapper
	) {
		String selectedProvider = properties.resolveProvider();
		PrescriptionOcrClient client = switch (selectedProvider) {
			case PrescriptionOcrProperties.PROVIDER_GEMINI -> new GeminiVisionOcrClient(properties, jsonMapper);
			case PrescriptionOcrProperties.PROVIDER_OPENAI -> new OpenAiVisionOcrClient(properties, jsonMapper);
			case PrescriptionOcrProperties.PROVIDER_CUSTOM -> new ExternalVisionOcrClient(properties, jsonMapper);
			case PrescriptionOcrProperties.PROVIDER_MOCK -> new MockPrescriptionOcrClient();
			default -> {
				log.warn("알 수 없는 OCR 프로바이더({})가 지정되어 기본 Mock 어댑터로 폴백합니다.", selectedProvider);
				yield new MockPrescriptionOcrClient();
			}
		};
		log.info("PrescriptionOcrClient activated: provider={}, adapter={}",
				selectedProvider, client.getClass().getSimpleName());
		return client;
	}
}
