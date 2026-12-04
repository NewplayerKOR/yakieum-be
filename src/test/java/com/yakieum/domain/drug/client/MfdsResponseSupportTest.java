package com.yakieum.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * MfdsResponseSupport 다형성 JSON 파싱 및 인증키 정규화 단위 테스트.
 */
class MfdsResponseSupportTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Test
	@DisplayName("body.items가 JSON Array, {item:[...]}, {item:{...}}, 빈 문자열(\"\") 어떤 형태여도 안전 파싱한다")
	void parseItemsHandlesPolymorphicBodies() {
		String arrayJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": [{"ITEM_SEQ": "202106092", "ITEM_NAME": "타이레놀정500밀리그람", "SPCLTY_PBLC": "일반의약품"}]
				  }
				}
				""";
		MfdsPageResult<MfdsPermitListItem> arrayResult = MfdsResponseSupport.parseItems(
				jsonMapper, arrayJson, MfdsPermitListItem.class
		);
		assertThat(arrayResult.totalCount()).isEqualTo(1);
		assertThat(arrayResult.items()).hasSize(1);
		assertThat(arrayResult.items().getFirst().itemSeq()).isEqualTo("202106092");

		String wrappedArrayJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 2,
				    "items": {
				      "item": [
				        {"ITEM_SEQ": "1001", "ITEM_NAME": "약A"},
				        {"ITEM_SEQ": "1002", "ITEM_NAME": "약B"}
				      ]
				    }
				  }
				}
				""";
		MfdsPageResult<MfdsPermitListItem> wrappedArrayResult = MfdsResponseSupport.parseItems(
				jsonMapper, wrappedArrayJson, MfdsPermitListItem.class
		);
		assertThat(wrappedArrayResult.totalCount()).isEqualTo(2);
		assertThat(wrappedArrayResult.items()).extracting(MfdsPermitListItem::itemSeq)
				.containsExactly("1001", "1002");

		String wrappedSingleJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {
				    "totalCount": 1,
				    "items": {
				      "item": {"ITEM_SEQ": "2001", "ITEM_NAME": "단일약"}
				    }
				  }
				}
				""";
		MfdsPageResult<MfdsPermitListItem> wrappedSingleResult = MfdsResponseSupport.parseItems(
				jsonMapper, wrappedSingleJson, MfdsPermitListItem.class
		);
		assertThat(wrappedSingleResult.totalCount()).isEqualTo(1);
		assertThat(wrappedSingleResult.items()).hasSize(1);
		assertThat(wrappedSingleResult.items().getFirst().itemName()).isEqualTo("단일약");

		String emptyStringJson = """
				{
				  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
				  "body": {"totalCount": 0, "items": ""}
				}
				""";
		MfdsPageResult<MfdsPermitListItem> emptyResult = MfdsResponseSupport.parseItems(
				jsonMapper, emptyStringJson, MfdsPermitListItem.class
		);
		assertThat(emptyResult.totalCount()).isZero();
		assertThat(emptyResult.items()).isEmpty();
	}

	@Test
	@DisplayName("header.resultCode 03은 빈 결과를 반환하고 그 외 오류 코드는 DRUG_EXTERNAL_API_ERROR를 발생시킨다")
	void parseItemsHandlesResultCodes() {
		String noDataJson = """
				{
				  "header": {"resultCode": "03", "resultMsg": "NODATA_ERROR"}
				}
				""";
		MfdsPageResult<MfdsPermitListItem> noDataResult = MfdsResponseSupport.parseItems(
				jsonMapper, noDataJson, MfdsPermitListItem.class
		);
		assertThat(noDataResult.totalCount()).isZero();
		assertThat(noDataResult.items()).isEmpty();

		String errorJson = """
				{
				  "header": {"resultCode": "30", "resultMsg": "SERVICE_KEY_IS_NOT_REGISTERED_ERROR"}
				}
				""";
		assertThatThrownBy(() -> MfdsResponseSupport.parseItems(jsonMapper, errorJson, MfdsPermitListItem.class))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}

	@Test
	@DisplayName("header·body 동시 누락 또는 비표준 게이트웨이 JSON 응답 수신 시 DRUG_EXTERNAL_API_ERROR(502)를 발생시킨다")
	void parseItemsRejectsNonStandardGatewayJson() {
		String[] malformedPayloads = {
				"{}",
				"""
				{"OpenAPI_ServiceResponse":{"cmmMsgHeader":{"errMsg":"SERVICE ERROR","returnReasonCode":"22"}}}
				""",
				"""
				{"message":"Too many requests"}
				""",
				"""
				{"header":{"resultMsg":"UNKNOWN ERROR"}}
				""",
				"""
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."}}
				""",
				"""
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":""}
				""",
				"""
				{"header":"invalid","body":{"totalCount":0,"items":[]}}
				"""
		};

		for (String payload : malformedPayloads) {
			assertThatThrownBy(() -> MfdsResponseSupport.parseItems(
					jsonMapper,
					payload,
					MfdsPermitListItem.class
			))
					.as("Payload should throw DRUG_EXTERNAL_API_ERROR: %s", payload)
					.isInstanceOf(BusinessException.class)
					.extracting("errorCode")
					.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	@Test
	@DisplayName("createRestClientBuilder는 JdkClientHttpRequestFactory를 사용하며 읽기 타임아웃을 정상 적용한다")
	void createRestClientBuilderUsesJdkClientHttpRequestFactoryAndEnforcesReadTimeout() throws IOException {
		JdkClientHttpRequestFactory requestFactory = MfdsResponseSupport.createRequestFactory(1500, 150);
		assertThat(requestFactory).isInstanceOf(JdkClientHttpRequestFactory.class);

		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/fast", exchange -> {
			byte[] body = "OK".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream os = exchange.getResponseBody()) {
				os.write(body);
			}
		});
		server.createContext("/slow", exchange -> {
			try {
				Thread.sleep(500);
			} catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
			}
			byte[] body = "SLOW".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream os = exchange.getResponseBody()) {
				os.write(body);
			}
		});
		server.start();

		try {
			String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
			RestClient restClient = MfdsResponseSupport.createRestClientBuilder(1500, 150)
					.baseUrl(baseUrl)
					.build();

			String fastBody = restClient.get().uri("/fast").retrieve().body(String.class);
			assertThat(fastBody).isEqualTo("OK");

			assertThatThrownBy(() -> restClient.get().uri("/slow").retrieve().body(String.class))
					.isInstanceOf(ResourceAccessException.class);
		} finally {
			server.stop(0);
		}
	}

	@Test
	@DisplayName("normalizeServiceKey는 Encoding/Decoding/혼합 키에서 리터럴 '+'를 공백으로 손상하지 않고 일관되게 정규화한다")
	void normalizeServiceKeyPreservesPlusAndDecodesPercentSequences() {
		assertThat(MfdsResponseSupport.normalizeServiceKey("abc%2Bdef%2Fghi%3D%3D")).isEqualTo("abc+def/ghi==");
		assertThat(MfdsResponseSupport.normalizeServiceKey("abc+def/ghi==")).isEqualTo("abc+def/ghi==");
		assertThat(MfdsResponseSupport.normalizeServiceKey("abc+def%2Fghi%3D%3D")).isEqualTo("abc+def/ghi==");
		assertThat(MfdsResponseSupport.normalizeServiceKey("  plainKey123  ")).isEqualTo("plainKey123");
		assertThat(MfdsResponseSupport.normalizeServiceKey(null)).isEmpty();
	}
}
