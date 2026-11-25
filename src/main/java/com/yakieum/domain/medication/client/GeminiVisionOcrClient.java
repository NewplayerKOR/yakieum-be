package com.yakieum.domain.medication.client;

import com.yakieum.domain.drug.client.MfdsResponseSupport;
import com.yakieum.domain.medication.config.PrescriptionOcrProperties;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google Gemini Vision API({@code phillog.ocr.provider=gemini}) 기반 처방전·약봉투 OCR 어댑터.
 */
public class GeminiVisionOcrClient implements PrescriptionOcrClient {

	private static final String PROVIDER_GEMINI = "GEMINI";
	private static final String HEADER_API_KEY = "x-goog-api-key";

	private final PrescriptionOcrProperties properties;
	private final RestClient restClient;
	private final JsonMapper jsonMapper;

	public GeminiVisionOcrClient(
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

	public GeminiVisionOcrClient(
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
		String endpointUrl = properties.resolvedGeminiBaseUrl()
				+ "/v1beta/models/" + properties.resolvedGeminiModel() + ":generateContent";
		Map<String, Object> payload = Map.of(
				"contents", List.of(
						Map.of("parts", List.of(
								Map.of("text", VisionOcrPromptSupport.PRESCRIPTION_OCR_PROMPT),
								Map.of("inline_data", Map.of(
										"mime_type", contentType,
										"data", Base64.getEncoder().encodeToString(imageBytes)
								))
						))
				),
				"generationConfig", Map.of(
						"responseMimeType", "application/json",
						"temperature", 0.1
				)
		);

		try {
			String rawResponse = restClient.post()
					.uri(endpointUrl)
					.header(HEADER_API_KEY, apiKey)
					.contentType(MediaType.APPLICATION_JSON)
					.body(payload)
					.retrieve()
					.body(String.class);

			String extractedText = extractCandidateText(rawResponse);
			return VisionOcrPromptSupport.parseStructuredResult(jsonMapper, PROVIDER_GEMINI, extractedText);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | JacksonException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
	}

	private String extractCandidateText(String rawResponse) throws JacksonException {
		if (rawResponse == null || rawResponse.isBlank()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		JsonNode root = jsonMapper.readTree(rawResponse);
		JsonNode candidates = root.path("candidates");
		if (!candidates.isArray() || candidates.isEmpty()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		JsonNode parts = candidates.get(0).path("content").path("parts");
		if (!parts.isArray() || parts.isEmpty()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		String text = parts.get(0).path("text").asString("");
		if (text.isBlank()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		return text;
	}
}
