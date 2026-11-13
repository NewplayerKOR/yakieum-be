package com.phillog.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * MfdsDurClient(식약처 DUR 품목정보 9종 OpenAPI 클라이언트) 단위 테스트.
 */
class MfdsDurClientTest {

	private static final MfdsDurProperties TEST_PROPERTIES = new MfdsDurProperties(
			"https://apis.data.go.kr/1471000/DURPrdlstInfoService03",
			"test-dur-key%2Bencoded",
			3000,
			5000,
			168
	);

	@Test
	@DisplayName("DUR 품목정보 및 임상 안전성 8종 일괄 조회 시 camelCase itemSeq 파라미터로 전 오퍼레이션을 호출·파싱한다")
	void fetchSafetyBundleQueriesAllEightOperations() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
		MfdsDurClient client = new MfdsDurClient(TEST_PROPERTIES, builder);

		String concomitantJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": [{
				      "ITEM_SEQ": "202106092",
				      "ITEM_NAME": "타이레놀정500밀리그람",
				      "MIXTURE_ITEM_SEQ": "199000111",
				      "MIXTURE_ITEM_NAME": "충돌약물",
				      "PROHBT_CONTENT": "중증 간독성 위험으로 병용금기"
				    }]
				  }
				}
				""";
		String pregnancyJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": {"item": {"ITEM_SEQ": "202106092", "GRADE": "1등급", "PROHBT_CONTENT": "임부 투여 금기"}}
				  }
				}
				""";
		String emptyJson = """
				{"header": {"resultCode": "03", "resultMsg": "NODATA_ERROR"}}
				""";

		mockServer.expect(requestTo(Matchers.allOf(
						Matchers.containsString("/getUsjntTabooInfoList03"),
						Matchers.containsString("itemSeq=202106092")
				)))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(concomitantJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getSpcifyAgrdeTabooInfoList03")))
				.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getPwnmTabooInfoList03")))
				.andRespond(withSuccess(pregnancyJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getCpctyAtentInfoList03")))
				.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getMdctnPdAtentInfoList03")))
				.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getOdsnAtentInfoList03")))
				.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getEfcyDplctInfoList03")))
				.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));
		mockServer.expect(requestTo(Matchers.containsString("/getSeobangjeongPartitnAtentInfoList03")))
				.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));

		DurSafetyBundle bundle = client.fetchSafetyBundleByItemSeq("202106092");

		mockServer.verify();
		assertThat(bundle.concomitantContraindications()).hasSize(1);
		assertThat(bundle.concomitantContraindications().getFirst().mixtureItemSeq()).isEqualTo("199000111");
		assertThat(bundle.pregnancyTaboos()).hasSize(1);
		assertThat(bundle.pregnancyTaboos().getFirst().grade()).isEqualTo("1등급");
		assertThat(bundle.ageTaboos()).isEmpty();
		assertThat(bundle.splitCautions()).isEmpty();
	}

	@Test
	@DisplayName("DUR 기본 품목정보(getDurPrdlstInfoList03) 조회 및 외부 API 오류 격리를 검증한다")
	void getDurProductInfoListAndErrorHandling() {
		RestClient.Builder builder1 = RestClient.builder();
		MockRestServiceServer mockServer1 = MockRestServiceServer.bindTo(builder1).build();
		MfdsDurClient client1 = new MfdsDurClient(TEST_PROPERTIES, builder1);

		String sampleJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": [{"ITEM_SEQ": "202106092", "ITEM_NAME": "타이레놀정", "EFFECT_NAME": "해열진통소염제"}]
				  }
				}
				""";

		mockServer1.expect(requestTo(Matchers.allOf(
						Matchers.containsString("/getDurPrdlstInfoList03"),
						Matchers.containsString("itemSeq=202106092")
				)))
				.andRespond(withSuccess(sampleJson, MediaType.APPLICATION_JSON));

		MfdsPageResult<MfdsDurItem> result = client1.getDurProductInfoList("202106092", null, 1, 10);
		mockServer1.verify();
		assertThat(result.items()).hasSize(1);
		assertThat(result.items().getFirst().effectName()).isEqualTo("해열진통소염제");

		RestClient.Builder builder2 = RestClient.builder();
		MockRestServiceServer mockServer2 = MockRestServiceServer.bindTo(builder2).build();
		MfdsDurClient client2 = new MfdsDurClient(TEST_PROPERTIES, builder2);
		mockServer2.expect(requestTo(Matchers.containsString("/getEfcyDplctInfoList03")))
				.andRespond(withServerError());

		assertThatThrownBy(() -> client2.getEfficacyDuplications("202106092", null, null, null, 1, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}
}
