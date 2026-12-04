package com.yakieum.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * MfdsPillIdentificationClient 단위 테스트 (Service03/01 동적 경로 해석, fetchPage 파싱, 오류 변환).
 */
class MfdsPillIdentificationClientTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Test
	@DisplayName("baseUrl의 서비스 버전에 따라 getMdcinGrnIdntfcInfoList03 또는 List01 경로를 동적으로 해석한다")
	void resolveEndpointUrlMatchesServiceVersion() {
		assertThat(MfdsPillIdentificationClient.resolveEndpointUrl(
				"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03"
		)).isEqualTo("https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03/getMdcinGrnIdntfcInfoList03");

		assertThat(MfdsPillIdentificationClient.resolveEndpointUrl(
				"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService01/"
		)).isEqualTo("https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService01/getMdcinGrnIdntfcInfoList01");

		assertThat(MfdsPillIdentificationClient.resolveEndpointUrl(
				"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03/getMdcinGrnIdntfcInfoList03"
		)).isEqualTo("https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03/getMdcinGrnIdntfcInfoList03");

		assertThat(MfdsPillIdentificationClient.resolveEndpointUrl(
				"https://custom-gateway.example.com/pill-api"
		)).isEqualTo("https://custom-gateway.example.com/pill-api/getMdcinGrnIdntfcInfoList03");
	}

	@Test
	@DisplayName("Service03 baseUrl로 fetchPage 호출 시 getMdcinGrnIdntfcInfoList03 경로를 호출하고 응답을 파싱한다")
	void fetchPageUsesService03EndpointAndParsesItems() {
		MfdsPillIdentificationProperties properties = new MfdsPillIdentificationProperties(
				true,
				"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03",
				"test-service-key",
				2000,
				3500,
				6
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		String responseJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "pageNo": 1,
				    "totalCount": 25519,
				    "numOfRows": 100,
				    "items": [
				      {
				        "ITEM_SEQ": "202106092",
				        "ITEM_NAME": "타이레놀정500밀리그람(아세트아미노펜)",
				        "ENTP_NAME": "한국존슨앤드존슨판매(유)",
				        "DRUG_SHAPE": "장방형",
				        "COLOR_CLASS1": "하양",
				        "COLOR_CLASS2": null,
				        "PRINT_FRONT": "TYLENOL",
				        "PRINT_BACK": "500",
				        "CHART": "흰색의 장방형 필름코팅정제",
				        "CLASS_NAME": "해열.진통.소염제",
				        "ITEM_IMAGE": "https://nedrug.mfds.go.kr/img/1"
				      }
				    ]
				  }
				}
				""";

		server.expect(requestTo(
						"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03/getMdcinGrnIdntfcInfoList03"
								+ "?serviceKey=test-service-key&pageNo=1&numOfRows=100&type=json"
				))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

		MfdsPillIdentificationClient client = new MfdsPillIdentificationClient(properties, builder, jsonMapper);
		MfdsPageResult<PillIdentifyItemResponse> result = client.fetchPage(1, 100);

		server.verify();
		assertThat(result.totalCount()).isEqualTo(25519);
		assertThat(result.items()).hasSize(1);
		assertThat(result.items().getFirst().itemSeq()).isEqualTo("202106092");
		assertThat(result.items().getFirst().drugShape()).isEqualTo("장방형");
	}

	@Test
	@DisplayName("Service01 baseUrl로 identify 호출 시 getMdcinGrnIdntfcInfoList01 경로와 페이징 메타데이터를 반환한다")
	void identifyUsesService01Endpoint() {
		MfdsPillIdentificationProperties properties = new MfdsPillIdentificationProperties(
				true,
				"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService01",
				"key01",
				2000,
				3500,
				6
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		String responseJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": {
				      "item": {
				        "ITEM_SEQ": "199900668",
				        "ITEM_NAME": "아스피린프로텍트정100밀리그람",
				        "ENTP_NAME": "바이엘코리아(주)",
				        "DRUG_SHAPE": "원형",
				        "COLOR_CLASS1": "하양",
				        "PRINT_FRONT": "BAYER"
				      }
				    }
				  }
				}
				""";

		server.expect(requestTo(
						"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService01/getMdcinGrnIdntfcInfoList01"
								+ "?serviceKey=key01&pageNo=1&numOfRows=20&type=json&print_front=BAYER"
				))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

		MfdsPillIdentificationClient client = new MfdsPillIdentificationClient(properties, builder, jsonMapper);
		PageResponse<PillIdentifyItemResponse> page = client.identify(null, null, "BAYER", null, 0, 20);

		server.verify();
		assertThat(page.totalElements()).isEqualTo(1);
		assertThat(page.content()).hasSize(1);
		assertThat(page.content().getFirst().itemSeq()).isEqualTo("199900668");
	}

	@Test
	@DisplayName("식약처 서버 5xx 오류 시 502 DRUG_EXTERNAL_API_ERROR로 변환한다")
	void fetchPageThrowsBusinessExceptionOnServerError() {
		MfdsPillIdentificationProperties properties = new MfdsPillIdentificationProperties(
				true,
				"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03",
				"key",
				2000,
				3500,
				6
		);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

		server.expect(method(HttpMethod.GET)).andRespond(withServerError());

		MfdsPillIdentificationClient client = new MfdsPillIdentificationClient(properties, builder, jsonMapper);
		assertThatThrownBy(() -> client.fetchPage(1, 100))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("TASK-P21-DEV-04: Base64 특수문자(+, /, =)가 포함된 Encoding/Decoding serviceKey 입력 모두 정확히 1회 퍼센트 인코딩한다")
	void encodesBase64ServiceKeyExactlyOnceForBothEncodedAndDecodedInputs() {
		String emptyResponseJson = """
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":{"totalCount":0,"items":[]}}
				""";
		String[] rawKeys = {
				"abc+def/ghi==",
				"abc%2Bdef%2Fghi%3D%3D"
		};
		String expectedEncodedKey = "abc%2Bdef%2Fghi%3D%3D";

		for (String rawKey : rawKeys) {
			MfdsPillIdentificationProperties properties = new MfdsPillIdentificationProperties(
					true,
					"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03",
					rawKey,
					2000,
					3500,
					6
			);
			RestClient.Builder builder = RestClient.builder();
			MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

			server.expect(requestTo(
							"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03/getMdcinGrnIdntfcInfoList03"
									+ "?serviceKey=" + expectedEncodedKey
									+ "&pageNo=1&numOfRows=100&type=json"
					))
					.andExpect(method(HttpMethod.GET))
					.andRespond(withSuccess(emptyResponseJson, MediaType.APPLICATION_JSON));

			server.expect(requestTo(
							"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03/getMdcinGrnIdntfcInfoList03"
									+ "?serviceKey=" + expectedEncodedKey
									+ "&pageNo=1&numOfRows=20&type=json&print_front=5%2F10%2BA"
					))
					.andExpect(method(HttpMethod.GET))
					.andRespond(withSuccess(emptyResponseJson, MediaType.APPLICATION_JSON));

			MfdsPillIdentificationClient client = new MfdsPillIdentificationClient(properties, builder, jsonMapper);
			client.fetchPage(1, 100);
			client.identify(null, null, "5/10+A", null, 0, 20);
			server.verify();
		}
	}
}
