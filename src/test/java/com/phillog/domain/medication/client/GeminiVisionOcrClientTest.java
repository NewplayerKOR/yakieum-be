package com.phillog.domain.medication.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.phillog.domain.medication.config.PrescriptionOcrProperties;
import com.phillog.domain.medication.dto.OcrExtractionResult;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * GeminiVisionOcrClient 단위 테스트 (정상 구조화 JSON/코드펜스 파싱, API 키 누락·서버 오류 502).
 */
class GeminiVisionOcrClientTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Test
	@DisplayName("Gemini API가 마크다운 코드펜스가 포함된 JSON을 반환해도 약품 초안을 정상 파싱한다")
	void extractParsesGeminiStructuredResponse() {
		PrescriptionOcrProperties props = new PrescriptionOcrProperties(
				"gemini", false, "GEMINI", null, "test-gemini-key",
				5000, 20000, "https://gemini.example.test", "gemini-2.5-flash", null, null
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		String geminiResponse = """
				{
				  "candidates": [
				    {
				      "content": {
				        "parts": [
				          {
				            "text": "```json\\n{\\"items\\":[{\\"rawMedicationName\\":\\"타이레놀정 500mg\\",\\"dosageAmount\\":1.0,\\"dosageUnit\\":\\"TABLET\\",\\"dailyDoseCount\\":3,\\"durationDays\\":3,\\"suggestedTimeSlots\\":[\\"MORNING\\",\\"LUNCH\\",\\"DINNER\\"],\\"confidence\\":0.95}]}\\n```"
				          }
				        ]
				      }
				    }
				  ]
				}
				""";

		server.expect(requestTo("https://gemini.example.test/v1beta/models/gemini-2.5-flash:generateContent"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("x-goog-api-key", "test-gemini-key"))
				.andRespond(withSuccess(geminiResponse, MediaType.APPLICATION_JSON));

		GeminiVisionOcrClient client = new GeminiVisionOcrClient(props, builder, jsonMapper);
		OcrExtractionResult result = client.extract(new byte[]{1, 2, 3}, "image/jpeg", "rx.jpg");

		server.verify();
		assertThat(result.provider()).isEqualTo("GEMINI");
		assertThat(result.items()).hasSize(1);
		assertThat(result.items().getFirst().rawMedicationName()).isEqualTo("타이레놀정 500mg");
		assertThat(result.items().getFirst().dosageAmount()).isEqualByComparingTo(BigDecimal.ONE);
		assertThat(result.items().getFirst().dosageUnit()).isEqualTo(DosageUnit.TABLET);
		assertThat(result.items().getFirst().suggestedTimeSlots())
				.containsExactly(TimeSlot.MORNING, TimeSlot.LUNCH, TimeSlot.DINNER);
	}

	@Test
	@DisplayName("API 키가 비어 있으면 502 OCR_EXTERNAL_API_ERROR를 반환한다")
	void extractRejectsMissingApiKey() {
		PrescriptionOcrProperties props = new PrescriptionOcrProperties(
				"gemini", false, "GEMINI", null, " ",
				5000, 20000, "https://gemini.example.test", "gemini-2.5-flash", null, null
		);
		GeminiVisionOcrClient client = new GeminiVisionOcrClient(props, RestClient.builder(), jsonMapper);

		assertThatThrownBy(() -> client.extract(new byte[]{1, 2, 3}, "image/jpeg", "rx.jpg"))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("Gemini API HTTP 5xx 장애 시 502 OCR_EXTERNAL_API_ERROR를 반환한다")
	void extractTranslatesHttpErrorToBadGateway() {
		PrescriptionOcrProperties props = new PrescriptionOcrProperties(
				"gemini", false, "GEMINI", null, "test-gemini-key",
				5000, 20000, "https://gemini.example.test", "gemini-2.5-flash", null, null
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		server.expect(requestTo("https://gemini.example.test/v1beta/models/gemini-2.5-flash:generateContent"))
				.andRespond(withServerError());

		GeminiVisionOcrClient client = new GeminiVisionOcrClient(props, builder, jsonMapper);

		assertThatThrownBy(() -> client.extract(new byte[]{1, 2, 3}, "image/png", "rx.png"))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_EXTERNAL_API_ERROR);
	}
}
