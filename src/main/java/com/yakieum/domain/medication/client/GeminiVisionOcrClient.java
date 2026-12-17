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
 * Google Gemini Vision API({@code yakieum.ocr.provider=gemini}) 기반 처방전·약봉투 OCR 어댑터이다.
 *
 * <p>이미지를 Base64 {@code inline_data}로 전송하고 JSON 출력 모드({@code responseMimeType=application/json})와
 * 낮은 temperature(0.1)를 지정해 구조화된 약품 후보 목록을 추출한다.
 */
public class GeminiVisionOcrClient implements PrescriptionOcrClient {

	private static final String PROVIDER_GEMINI = "GEMINI";
	// API 키가 URL 쿼리스트링이나 프록시 액세스 로그에 노출되지 않도록 전용 HTTP 헤더로 전달한다.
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

	/**
	 * 단위·통합 테스트에서 커스텀 {@link RestClient.Builder}를 주입하기 위한 보조 생성자이다.
	 */
	public GeminiVisionOcrClient(
			PrescriptionOcrProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this.properties = properties;
		this.restClient = restClientBuilder.build();
		this.jsonMapper = jsonMapper;
	}

	/**
	 * Gemini {@code generateContent} Vision API를 호출해 처방전 이미지에서 약품 후보 목록을 추출한다.
	 *
	 * @throws BusinessException API 키가 미설정이거나 외부 호출·응답 파싱에 실패하면 {@link ErrorCode#OCR_EXTERNAL_API_ERROR}를 발생시킨다.
	 */
	@Override
	public OcrExtractionResult extract(byte[] imageBytes, String contentType, String originalFilename) {
		String apiKey = properties.apiKey() == null ? "" : properties.apiKey().trim();
		if (apiKey.isEmpty()) {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
		String endpointUrl = properties.resolvedGeminiBaseUrl()
				+ "/v1beta/models/" + properties.resolvedGeminiModel() + ":generateContent";
		// JSON 응답 강제와 낮은 temperature(0.1)로 자유 서술을 억제하고 추출 결과의 일관성을 높인다.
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
			// 외부 API 오류 상세가 클라이언트에 노출되지 않도록 도메인 공통 오류 코드로 정규화한다.
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}
	}

	// Gemini generateContent 응답 JSON의 candidates[0].content.parts[0].text 본문을 추출한다.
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
