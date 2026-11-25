package com.yakieum.domain.medication.client;

import com.yakieum.domain.drug.client.MfdsResponseSupport;
import com.yakieum.domain.medication.config.PrescriptionOcrProperties;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAI Chat Completions Vision 및 OpenAI 호환 API({@code yakieum.ocr.provider=openai}) 기반 처방전·약봉투 OCR 어댑터.
 */
public class OpenAiVisionOcrClient implements PrescriptionOcrClient {

	private static final String PROVIDER_OPENAI = "OPENAI";

	private final PrescriptionOcrProperties properties;
	private final RestClient restClient;
	private final JsonMapper jsonMapper;

	public OpenAiVisionOcrClient(
			PrescriptionOcrProperties properties,
			JsonMapper jsonMapper
	) {
		this(
				properties,
				MfdsResponseSupport.createRestClientBuilder(
						properties.resolvedConnectTimeoutMs(),
						properties.resolvedReadTimeoutMs()
				),
				jsonMapper
		);
	}

	public OpenAiVisionOcrClient(
			PrescriptionOcrProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this.properties = properties;
		this.restClient = restClientBuilder.build();
		this.jsonMapper = jsonMapper;
	}

	@Override
	public OcrExtractionResult extract(byte[] imageBytes, String contentType, String originalFilename) {
		String apiKey = properties.apiKey() == null ? "" : properties.apiKey().trim();
		if (apiKey.isEmpty()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		String endpointUrl = properties.resolvedOpenaiBaseUrl() + "/chat/completions";
		String dataUri = "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(imageBytes);

		Map<String, Object> payload = Map.of(
				"model", properties.resolvedOpenaiModel(),
				"temperature", 0.1,
				"response_format", Map.of("type", "json_object"),
				"messages", List.of(
						Map.of(
								"role", "user",
								"content", List.of(
										Map.of("type", "text", "text", VisionOcrPromptSupport.PRESCRIPTION_OCR_PROMPT),
										Map.of("type", "image_url", "image_url", Map.of("url", dataUri))
								)
						)
				)
		);

		try {
			String rawResponse = restClient.post()
					.uri(endpointUrl)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
					.contentType(MediaType.APPLICATION_JSON)
					.body(payload)
					.retrieve()
					.body(String.class);

			String content = extractMessageContent(rawResponse);
			return VisionOcrPromptSupport.parseStructuredResult(jsonMapper, PROVIDER_OPENAI, content);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | JacksonException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
	}

	private String extractMessageContent(String rawResponse) throws JacksonException {
		if (rawResponse == null || rawResponse.isBlank()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		JsonNode root = jsonMapper.readTree(rawResponse);
		JsonNode choices = root.path("choices");
		if (!choices.isArray() || choices.isEmpty()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		String content = choices.get(0).path("message").path("content").asString("");
		if (content.isBlank()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		return content;
	}
}
