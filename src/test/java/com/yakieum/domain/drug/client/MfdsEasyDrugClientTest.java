package com.yakieum.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient.MfdsSearchResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.Optional;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * MfdsEasyDrugClient(@HttpExchange 기반 식약처 e약은요 클라이언트) 단위 테스트.
 */
class MfdsEasyDrugClientTest {

	private static final MfdsEasyDrugProperties TEST_PROPERTIES = new MfdsEasyDrugProperties(
			"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService",
			"test-service-key%2Bencoded",
			3000,
			5000,
			168
	);

	@Test
	@DisplayName("제품명 검색 시 @HttpExchange 인터페이스를 통해 JSON 응답을 파싱하고 rawPayload 맵으로 변환한다")
	void searchByItemNameParsesJsonResponse() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
		MfdsEasyDrugClient client = new MfdsEasyDrugClient(TEST_PROPERTIES, builder);

		String sampleJson = """
				{
				  "header": {
				    "resultCode": "00",
				    "resultMsg": "NORMAL SERVICE."
				  },
				  "body": {
				    "pageNo": 1,
				    "totalCount": 1,
				    "numOfRows": 10,
				    "items": [
				      {
				        "entpName": "(주)한국얀센",
				        "itemName": "타이레놀정500밀리그람(아세트아미노펜)",
				        "itemSeq": "202106092",
				        "efcyQesitm": "<p>감기로 인한 발열 및 통증, 두통</p>",
				        "useMethodQesitm": "<p>만 12세 이상 소아 및 성인: 1회 1~2정</p>",
				        "atpnWarnQesitm": "<p>매일 세잔 이상 정기적 음주자 주의</p>",
				        "atpnQesitm": "<p>고령자, 소아, 임부는 의사 또는 약사와 상의할 것</p>",
				        "intrcQesitm": "<p>바르비탈계 약물, 알코올 병용 주의</p>",
				        "seQesitm": "<p>쇼크, 발진 등이 나타날 수 있습니다.</p>",
				        "depositMethodQesitm": "<p>실온 보관</p>",
				        "openDe": "20210101",
				        "updateDe": "20240501",
				        "itemImage": "https://nedrug.mfds.go.kr/itemImage/202106092"
				      }
				    ]
				  }
				}
				""";

		mockServer.expect(requestTo(Matchers.startsWith(
						"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService/getDrbEasyDrugList")))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(sampleJson, MediaType.APPLICATION_JSON));

		MfdsSearchResult result = client.searchByItemName("타이레놀", 1, 10);

		mockServer.verify();
		assertThat(result.totalCount()).isEqualTo(1);
		assertThat(result.items()).hasSize(1);
		MfdsDrugItem item = result.items().getFirst();
		assertThat(item.itemSeq()).isEqualTo("202106092");
		assertThat(item.itemName()).isEqualTo("타이레놀정500밀리그람(아세트아미노펜)");
		assertThat(item.toRawPayloadMap()).containsEntry("itemSeq", "202106092");
		assertThat(MfdsEasyDrugClient.cleanHtmlText(item.efcyQesitm()))
				.isEqualTo("감기로 인한 발열 및 통증, 두통");
	}

	@Test
	@DisplayName("품목기준코드(itemSeq) 조회 시 데이터 없음(resultCode=03) 응답이면 Optional.empty()를 반환한다")
	void findByItemSeqReturnsEmptyOnNoDataResultCode() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
		MfdsEasyDrugClient client = new MfdsEasyDrugClient(TEST_PROPERTIES, builder);

		String noDataJson = """
				{
				  "header": {
				    "resultCode": "03",
				    "resultMsg": "NODATA_ERROR"
				  }
				}
				""";

		mockServer.expect(requestTo(Matchers.startsWith(
						"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService/getDrbEasyDrugList")))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(noDataJson, MediaType.APPLICATION_JSON));

		Optional<MfdsDrugItem> itemOpt = client.findByItemSeq("999999999");

		mockServer.verify();
		assertThat(itemOpt).isEmpty();
	}

	@Test
	@DisplayName("식약처 서버 5xx 오류 또는 에러 resultCode(예: 22 트래픽 초과) 수신 시 DRUG_EXTERNAL_API_ERROR(502) 예외를 던진다")
	void throwsDrugExternalApiErrorOnFailure() {
		RestClient.Builder builder1 = RestClient.builder();
		MockRestServiceServer mockServer1 = MockRestServiceServer.bindTo(builder1).build();
		MfdsEasyDrugClient client1 = new MfdsEasyDrugClient(TEST_PROPERTIES, builder1);

		mockServer1.expect(requestTo(Matchers.startsWith(
						"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService/getDrbEasyDrugList")))
				.andRespond(withServerError());

		assertThatThrownBy(() -> client1.searchByItemName("타이레놀", 1, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);

		RestClient.Builder builder2 = RestClient.builder();
		MockRestServiceServer mockServer2 = MockRestServiceServer.bindTo(builder2).build();
		MfdsEasyDrugClient client2 = new MfdsEasyDrugClient(TEST_PROPERTIES, builder2);

		String errorCodeJson = """
				{
				  "header": {
				    "resultCode": "22",
				    "resultMsg": "LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR"
				  }
				}
				""";

		mockServer2.expect(requestTo(Matchers.startsWith(
						"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService/getDrbEasyDrugList")))
				.andRespond(withSuccess(errorCodeJson, MediaType.APPLICATION_JSON));

		assertThatThrownBy(() -> client2.searchByItemName("타이레놀", 1, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("header·body가 모두 없거나 비표준 게이트웨이 JSON 응답 수신 시 빈 결과 대신 DRUG_EXTERNAL_API_ERROR(502) 예외를 던진다")
	void throwsDrugExternalApiErrorOnNonStandardGatewayJson() {
		String[] nonStandardPayloads = {
				"{}",
				"""
				{"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR","returnReasonCode":"22"}}}
				""",
				"""
				{"header":{"resultMsg":"GATEWAY ERROR"}}
				""",
				"""
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."}}
				"""
		};

		for (String payload : nonStandardPayloads) {
			RestClient.Builder builder = RestClient.builder();
			MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
			MfdsEasyDrugClient client = new MfdsEasyDrugClient(TEST_PROPERTIES, builder);

			mockServer.expect(requestTo(Matchers.startsWith(
							"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService/getDrbEasyDrugList")))
					.andRespond(withSuccess(payload, MediaType.APPLICATION_JSON));

			assertThatThrownBy(() -> client.findByItemSeq("199201802"))
					.as("Payload should throw DRUG_EXTERNAL_API_ERROR: %s", payload)
					.isInstanceOf(BusinessException.class)
					.extracting("errorCode")
					.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);

			mockServer.verify();
		}
	}

	@Test
	@DisplayName("HTML 태그 정제 및 URL 인코딩된 인증키 디코딩 정규화가 정확히 동작한다")
	void cleanHtmlAndNormalizeServiceKey() {
		String rawHtml = "<p>성인은 1회 1정 복용합니다.</p><p>충분한 물과 함께<br/>복용하십시오.</p>";
		assertThat(MfdsEasyDrugClient.cleanHtmlText(rawHtml))
				.isEqualTo("성인은 1회 1정 복용합니다.\n충분한 물과 함께\n복용하십시오.");

		assertThat(MfdsEasyDrugClient.normalizeServiceKey("abc%2Bdef%3D%3D"))
				.isEqualTo("abc+def==");
		assertThat(MfdsEasyDrugClient.normalizeServiceKey("plainKey123"))
				.isEqualTo("plainKey123");
	}

	@Test
	@DisplayName("Base64 특수문자(+, /, =)가 포함된 Encoding/Decoding serviceKey 입력 모두 정확히 1회 퍼센트 인코딩해 전송한다")
	void encodesBase64ServiceKeyExactlyOnce() {
		String emptyJson = """
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":{"totalCount":0,"items":[]}}
				""";
		for (String rawKey : new String[]{"abc+def/ghi==", "abc%2Bdef%2Fghi%3D%3D"}) {
			MfdsEasyDrugProperties props = new MfdsEasyDrugProperties(
					"https://apis.data.go.kr/1471000/DrbEasyDrugInfoService",
					rawKey,
					3000,
					5000,
					168
			);
			RestClient.Builder builder = RestClient.builder();
			MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
			MfdsEasyDrugClient client = new MfdsEasyDrugClient(props, builder);

			mockServer.expect(requestTo(Matchers.allOf(
							Matchers.containsString("serviceKey=abc%2Bdef%2Fghi%3D%3D"),
							Matchers.not(Matchers.containsString("%252B"))
					)))
					.andExpect(method(HttpMethod.GET))
					.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));

			client.findByItemSeq("202106092");
			mockServer.verify();
		}
	}
}
