package com.yakieum.domain.medication.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yakieum.domain.medication.config.PrescriptionOcrProperties;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAiVisionOcrClient 단위 테스트 (OpenAI 및 호환 Vision API 응답 파싱, API 키 누락·장애 502).
 */
class OpenAiVisionOcrClientTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Test
	@DisplayName("OpenAI Vision API JSON 응답을 OcrExtractionResult로 정상 변환한다")
	void extractParsesOpenAiStructuredResponse() {
		PrescriptionOcrProperties props = new PrescriptionOcrProperties(
				"openai", false, "OPENAI", null, "test-openai-key",
				5000, 20000, null, null, "https://openai.example.test/v1", "gpt-4o-mini"
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		String openaiResponse = """
				{
				  "choices": [
				    {
				      "message": {
				        "content": "{\\"items\\":[{\\"rawMedicationName\\":\\"노바스크정 5mg\\",\\"dosageAmount\\":1,\\"dosageUnit\\":\\"TABLET\\",\\"dailyDoseCount\\":1,\\"durationDays\\":30,\\"suggestedTimeSlots\\":[\\"MORNING\\"],\\"confidence\\":0.91}]}"
				      }
				    }
				  ]
				}
				""";

		server.expect(requestTo("https://openai.example.test/v1/chat/completions"))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-openai-key"))
				.andRespond(withSuccess(openaiResponse, MediaType.APPLICATION_JSON));

		OpenAiVisionOcrClient client = new OpenAiVisionOcrClient(props, builder, jsonMapper);
		OcrExtractionResult result = client.extract(new byte[]{9, 8, 7}, "image/webp", "bag.webp");

		server.verify();
		assertThat(result.provider()).isEqualTo("OPENAI");
		assertThat(result.items()).hasSize(1);
		assertThat(result.items().getFirst().rawMedicationName()).isEqualTo("노바스크정 5mg");
		assertThat(result.items().getFirst().dosageUnit()).isEqualTo(DosageUnit.TABLET);
		assertThat(result.items().getFirst().durationDays()).isEqualTo(30);
		assertThat(result.items().getFirst().suggestedTimeSlots()).containsExactly(TimeSlot.MORNING);
	}

	@Test
	@DisplayName("API 키가 없거나 외부 장애 시 502 OCR_EXTERNAL_API_ERROR를 반환한다")
	void extractThrowsBadGatewayOnMissingKeyOrHttpError() {
		PrescriptionOcrProperties missingKeyProps = new PrescriptionOcrProperties(
				"openai", false, "OPENAI", null, "",
				5000, 20000, null, null, "https://openai.example.test/v1", "gpt-4o-mini"
		);
		OpenAiVisionOcrClient noKeyClient = new OpenAiVisionOcrClient(missingKeyProps, RestClient.builder(), jsonMapper);
		assertThatThrownBy(() -> noKeyClient.extract(new byte[]{1}, "image/jpeg", "rx.jpg"))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_EXTERNAL_API_ERROR);

		PrescriptionOcrProperties errorProps = new PrescriptionOcrProperties(
				"openai", false, "OPENAI", null, "test-openai-key",
				5000, 20000, null, null, "https://openai.example.test/v1", "gpt-4o-mini"
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo("https://openai.example.test/v1/chat/completions"))
				.andRespond(withServerError());

		OpenAiVisionOcrClient errorClient = new OpenAiVisionOcrClient(errorProps, builder, jsonMapper);
		assertThatThrownBy(() -> errorClient.extract(new byte[]{1}, "image/jpeg", "rx.jpg"))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.OCR_EXTERNAL_API_ERROR);
	}
}
