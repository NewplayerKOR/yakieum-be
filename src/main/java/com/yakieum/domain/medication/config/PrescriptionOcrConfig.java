package com.yakieum.domain.medication.config;

import com.yakieum.domain.medication.client.ExternalVisionOcrClient;
import com.yakieum.domain.medication.client.GeminiVisionOcrClient;
import com.yakieum.domain.medication.client.MockPrescriptionOcrClient;
import com.yakieum.domain.medication.client.OpenAiVisionOcrClient;
import com.yakieum.domain.medication.client.PrescriptionOcrClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code yakieum.ocr.provider} 환경변수(mock | gemini | openai | custom)에 따라
 * 단일 {@link PrescriptionOcrClient} 구현체 빈을 선택·등록하는 설정 클래스이다.
 */
@Slf4j
@Configuration
public class PrescriptionOcrConfig {

	/**
	 * 정규화된 프로바이더 설정에 해당하는 OCR 클라이언트를 생성해 스프링 빈으로 등록한다.
	 *
	 * <p>미지원 프로바이더 값이 전달되더라도 애플리케이션 기동이 실패하지 않도록 경고 로그를 남기고
	 * {@link MockPrescriptionOcrClient}로 안전하게 폴백한다.
	 */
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
