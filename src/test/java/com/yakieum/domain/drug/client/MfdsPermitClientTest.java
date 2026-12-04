package com.yakieum.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitIngredientItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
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
 * MfdsPermitClient(식약처 의약품 제품 허가정보 3종 OpenAPI 클라이언트) 단위 테스트.
 */
class MfdsPermitClientTest {

	private static final MfdsPermitProperties TEST_PROPERTIES = new MfdsPermitProperties(
			"https://apis.data.go.kr/1471000/DrugPrdtPrmsnInfoService08",
			"test-permit-key%2Bencoded",
			3000,
			5000,
			168
	);

	@Test
	@DisplayName("제품 허가 목록(getDrugPrdtPrmsnInq08) 조회 시 snake_case/prdlst_Stdr_code 파라미터를 전송하고 전문/일반 및 취소 여부를 파싱한다")
	void searchPermitListParsesItemsAndCancelStatus() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
		MfdsPermitClient client = new MfdsPermitClient(TEST_PROPERTIES, builder);

		String sampleJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 2,
				    "items": {
				      "item": [
				        {
				          "ITEM_SEQ": "200808876",
				          "ITEM_NAME": "노바스크정5밀리그람(암로디핀베실산염)",
				          "ENTP_NAME": "한국화이자제약(주)",
				          "SPCLTY_PBLC": "전문의약품",
				          "BIG_PRDT_IMG_URL": "https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/123",
				          "CANCEL_NAME": "정상",
				          "ITEM_INGR_NAME": "암로디핀베실산염"
				        },
				        {
				          "ITEM_SEQ": "199900001",
				          "ITEM_NAME": "구형취하품목정",
				          "ENTP_NAME": "테스트제약",
				          "SPCLTY_PBLC": "전문의약품",
				          "CANCEL_NAME": "취하"
				        }
				      ]
				    }
				  }
				}
				""";

		mockServer.expect(requestTo(Matchers.allOf(
						Matchers.containsString("/getDrugPrdtPrmsnInq08"),
						Matchers.containsString("item_name="),
						Matchers.containsString("type=json")
				)))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(sampleJson, MediaType.APPLICATION_JSON));

		MfdsPageResult<MfdsPermitListItem> result = client.searchPermitList("노바스크", null, 1, 10);

		mockServer.verify();
		assertThat(result.totalCount()).isEqualTo(2);
		assertThat(result.items()).hasSize(2);
		assertThat(result.items().get(0).spcltyPblc()).isEqualTo("전문의약품");
		assertThat(result.items().get(0).isCanceled()).isFalse();
		assertThat(result.items().get(1).isCanceled()).isTrue();
	}

	@Test
	@DisplayName("제품 허가 상세(getDrugPrdtPrmsnDtlInq08) 조회 시 item_seq 파라미터와 XML DOC 필드를 파싱한다")
	void findPermitDetailByItemSeqParsesSingleObjectAndDocs() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
		MfdsPermitClient client = new MfdsPermitClient(TEST_PROPERTIES, builder);

		String sampleJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": {
				      "item": {
				        "ITEM_SEQ": "200808876",
				        "ITEM_NAME": "노바스크정5밀리그람",
				        "ENTP_NAME": "한국화이자제약(주)",
				        "ETC_OTC_CODE": "전문의약품",
				        "CHART": "흰색의 팔각형 정제",
				        "MAIN_ITEM_INGR": "암로디핀베실산염 6.944mg",
				        "CANCEL_NAME": "정상",
				        "STORAGE_METHOD": "기밀용기, 실온보관",
				        "EE_DOC_DATA": "<DOC><SECTION><ARTICLE><PARAGRAPH>고혈압</PARAGRAPH></ARTICLE></SECTION></DOC>",
				        "UD_DOC_DATA": "<DOC><SECTION><ARTICLE><PARAGRAPH>1일 1회 5mg</PARAGRAPH></ARTICLE></SECTION></DOC>",
				        "NB_DOC_DATA": "<DOC><SECTION><ARTICLE title=\\"1. 경고\\"><PARAGRAPH>주의</PARAGRAPH></ARTICLE></SECTION></DOC>",
				        "PN_DOC_DATA": "<DOC><SECTION><ARTICLE><PARAGRAPH>어지러움 주의</PARAGRAPH></ARTICLE></SECTION></DOC>"
				      }
				    }
				  }
				}
				""";

		mockServer.expect(requestTo(Matchers.allOf(
						Matchers.containsString("/getDrugPrdtPrmsnDtlInq08"),
						Matchers.containsString("item_seq=200808876")
				)))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(sampleJson, MediaType.APPLICATION_JSON));

		Optional<MfdsPermitDetailItem> detailOpt = client.findPermitDetailByItemSeq("200808876");

		mockServer.verify();
		assertThat(detailOpt).isPresent();
		MfdsPermitDetailItem detail = detailOpt.get();
		assertThat(detail.chart()).isEqualTo("흰색의 팔각형 정제");
		assertThat(MfdsXmlDocParser.extractPlainText(detail.eeDocData())).isEqualTo("고혈압");
		assertThat(MfdsXmlDocParser.extractPlainText(detail.pnDocData())).isEqualTo("어지러움 주의");
		assertThat(detail.toRawPayloadMap()).containsEntry("ETC_OTC_CODE", "전문의약품");
	}

	@Test
	@DisplayName("주성분 상세(getDrugPrdtMcpnDtlInq08) 조회 시 Item_seq 파라미터를 전송하고 5xx 장애 시 DRUG_EXTERNAL_API_ERROR를 반환한다")
	void findMainIngredientsAndErrorHandling() {
		RestClient.Builder builder1 = RestClient.builder();
		MockRestServiceServer mockServer1 = MockRestServiceServer.bindTo(builder1).build();
		MfdsPermitClient client1 = new MfdsPermitClient(TEST_PROPERTIES, builder1);

		String sampleJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": [
				      {
				        "ITEM_SEQ": "200808876",
				        "PRDUCT": "노바스크정5밀리그람",
				        "MTRAL_NM": "암로디핀베실산염",
				        "MTRAL_CODE": "M001",
				        "QNT": "6.944",
				        "INGD_UNIT_CD": "mg"
				      }
				    ]
				  }
				}
				""";

		mockServer1.expect(requestTo(Matchers.allOf(
						Matchers.containsString("/getDrugPrdtMcpnDtlInq08"),
						Matchers.containsString("Item_seq=200808876")
				)))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess(sampleJson, MediaType.APPLICATION_JSON));

		MfdsPageResult<MfdsPermitIngredientItem> ingredients =
				client1.findMainIngredientsByItemSeq("200808876", 1, 10);
		mockServer1.verify();
		assertThat(ingredients.items()).hasSize(1);
		assertThat(ingredients.items().getFirst().mtralNm()).isEqualTo("암로디핀베실산염");

		RestClient.Builder builder2 = RestClient.builder();
		MockRestServiceServer mockServer2 = MockRestServiceServer.bindTo(builder2).build();
		MfdsPermitClient client2 = new MfdsPermitClient(TEST_PROPERTIES, builder2);
		mockServer2.expect(requestTo(Matchers.containsString("/getDrugPrdtPrmsnInq08")))
				.andRespond(withServerError());

		assertThatThrownBy(() -> client2.searchPermitList("타이레놀", null, 1, 10))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("Base64 특수문자(+, /, =)가 포함된 Encoding/Decoding serviceKey 입력 모두 정확히 1회 퍼센트 인코딩해 전송한다")
	void encodesBase64ServiceKeyExactlyOnce() {
		String emptyJson = """
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":{"totalCount":0,"items":[]}}
				""";
		for (String rawKey : new String[]{"abc+def/ghi==", "abc%2Bdef%2Fghi%3D%3D"}) {
			MfdsPermitProperties props = new MfdsPermitProperties(
					"https://apis.data.go.kr/1471000/DrugPrdtPrmsnInfoService08",
					rawKey,
					3000,
					5000,
					168
			);
			RestClient.Builder builder = RestClient.builder();
			MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
			MfdsPermitClient client = new MfdsPermitClient(props, builder);

			mockServer.expect(requestTo(Matchers.allOf(
							Matchers.containsString("serviceKey=abc%2Bdef%2Fghi%3D%3D"),
							Matchers.not(Matchers.containsString("%252B"))
					)))
					.andExpect(method(HttpMethod.GET))
					.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));

			client.searchPermitList(null, "200808876", 1, 10);
			mockServer.verify();
		}
	}
}
