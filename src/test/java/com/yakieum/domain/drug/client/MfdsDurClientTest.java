package com.yakieum.domain.drug.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
			2000,
			3500,
			168
	);

	private static final List<String> SINGLE_RULE_PATHS = List.of(
			"/getSpcifyAgrdeTabooInfoList03",
			"/getPwnmTabooInfoList03",
			"/getCpctyAtentInfoList03",
			"/getMdctnPdAtentInfoList03",
			"/getOdsnAtentInfoList03",
			"/getEfcyDplctInfoList03",
			"/getSeobangjeongPartitnAtentInfoList03"
	);

	private static final String CONCOMITANT_JSON = """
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

	private static final String PREGNANCY_JSON = """
			{
			  "header": {"resultCode": "00", "resultMsg": "NORMAL SERVICE."},
			  "body": {
			    "totalCount": 1,
			    "items": {"item": {"ITEM_SEQ": "202106092", "GRADE": "1등급", "PROHBT_CONTENT": "임부 투여 금기"}}
			  }
			}
			""";

	private static final String EMPTY_JSON = """
			{"header": {"resultCode": "03", "resultMsg": "NODATA_ERROR"}}
			""";

	@Test
	@DisplayName("DUR 안전성 8종 일괄 조회 시 Virtual Thread로 8개 오퍼레이션을 동시 병렬 호출하고 병용금기(100)·단일규칙(10) numOfRows를 차등 전송한다")
	void fetchSafetyBundleQueriesAllEightOperationsConcurrentlyWithDifferentialPageSizes() throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

		CountDownLatch allEightInFlightLatch = new CountDownLatch(8);
		Map<String, String> capturedQueries = new ConcurrentHashMap<>();

		List<String> allPaths = List.of(
				"/getUsjntTabooInfoList03",
				"/getSpcifyAgrdeTabooInfoList03",
				"/getPwnmTabooInfoList03",
				"/getCpctyAtentInfoList03",
				"/getMdctnPdAtentInfoList03",
				"/getOdsnAtentInfoList03",
				"/getEfcyDplctInfoList03",
				"/getSeobangjeongPartitnAtentInfoList03"
		);

		for (String path : allPaths) {
			server.createContext(path, exchange -> {
				capturedQueries.put(path, exchange.getRequestURI().getRawQuery());
				allEightInFlightLatch.countDown();
				try {
					boolean allArrivedConcurrently = allEightInFlightLatch.await(1500, TimeUnit.MILLISECONDS);
					if (!allArrivedConcurrently) {
						writeResponse(exchange, 504, "{\"error\":\"sequential execution detected\"}");
						return;
					}
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					writeResponse(exchange, 500, "{}");
					return;
				}
				String payload = switch (path) {
					case "/getUsjntTabooInfoList03" -> CONCOMITANT_JSON;
					case "/getPwnmTabooInfoList03" -> PREGNANCY_JSON;
					default -> EMPTY_JSON;
				};
				writeResponse(exchange, 200, payload);
			});
		}
		server.start();

		try {
			MfdsDurProperties localProps = new MfdsDurProperties(
					"http://127.0.0.1:" + server.getAddress().getPort(),
					"test-dur-key%2Bencoded",
					2000,
					3500,
					168
			);
			MfdsDurClient client = new MfdsDurClient(localProps);

			DurSafetyBundle bundle = client.fetchSafetyBundleByItemSeq("202106092");

			assertThat(capturedQueries).hasSize(8);
			assertThat(capturedQueries.get("/getUsjntTabooInfoList03"))
					.contains("itemSeq=202106092")
					.contains("numOfRows=100");
			for (String singleRulePath : SINGLE_RULE_PATHS) {
				assertThat(capturedQueries.get(singleRulePath))
						.as("Query for %s", singleRulePath)
						.contains("itemSeq=202106092")
						.contains("numOfRows=10");
			}

			assertThat(bundle.concomitantContraindications()).hasSize(1);
			assertThat(bundle.concomitantContraindications().getFirst().mixtureItemSeq()).isEqualTo("199000111");
			assertThat(bundle.pregnancyTaboos()).hasSize(1);
			assertThat(bundle.pregnancyTaboos().getFirst().grade()).isEqualTo("1등급");
			assertThat(bundle.ageTaboos()).isEmpty();
			assertThat(bundle.splitCautions()).isEmpty();
		} finally {
			server.stop(0);
		}
	}

	@Test
	@DisplayName("DUR 8종 병렬 호출 중 일부(1~7종) 오퍼레이션 실패 시 성공 결과는 보존하고 실패 슬롯만 빈 리스트로 부분 폴백한다")
	void fetchSafetyBundleAppliesPartialFallbackWhenSomeOperationsFail() throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

		server.createContext("/getUsjntTabooInfoList03", exchange -> writeResponse(exchange, 200, CONCOMITANT_JSON));
		server.createContext("/getSpcifyAgrdeTabooInfoList03", exchange -> writeResponse(exchange, 500, "Internal Server Error"));
		server.createContext("/getPwnmTabooInfoList03", exchange -> writeResponse(exchange, 200, PREGNANCY_JSON));
		server.createContext("/getCpctyAtentInfoList03", exchange -> writeResponse(exchange, 200, "{}"));
		server.createContext("/getMdctnPdAtentInfoList03", exchange -> writeResponse(exchange, 200, EMPTY_JSON));
		server.createContext("/getOdsnAtentInfoList03", exchange -> writeResponse(exchange, 200, EMPTY_JSON));
		server.createContext("/getEfcyDplctInfoList03", exchange -> writeResponse(exchange, 200, EMPTY_JSON));
		server.createContext("/getSeobangjeongPartitnAtentInfoList03", exchange -> writeResponse(exchange, 200, EMPTY_JSON));
		server.start();

		try {
			MfdsDurProperties localProps = new MfdsDurProperties(
					"http://127.0.0.1:" + server.getAddress().getPort(),
					"test-dur-key%2Bencoded",
					2000,
					3500,
					168
			);
			MfdsDurClient client = new MfdsDurClient(localProps);

			DurSafetyBundle bundle = client.fetchSafetyBundleByItemSeq("202106092");

			assertThat(bundle.concomitantContraindications()).hasSize(1);
			assertThat(bundle.pregnancyTaboos()).hasSize(1);
			assertThat(bundle.ageTaboos()).isEmpty();
			assertThat(bundle.dosageCautions()).isEmpty();
			assertThat(bundle.durationCautions()).isEmpty();
			assertThat(bundle.elderlyCautions()).isEmpty();
			assertThat(bundle.efficacyDuplications()).isEmpty();
			assertThat(bundle.splitCautions()).isEmpty();
		} finally {
			server.stop(0);
		}
	}

	@Test
	@DisplayName("DUR 8종 병렬 호출이 전원 실패(8/8 실패)하면 DRUG_EXTERNAL_API_ERROR 예외를 발생시킨다")
	void fetchSafetyBundleThrowsWhenAllEightOperationsFail() throws IOException {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

		List<String> allPaths = List.of(
				"/getUsjntTabooInfoList03",
				"/getSpcifyAgrdeTabooInfoList03",
				"/getPwnmTabooInfoList03",
				"/getCpctyAtentInfoList03",
				"/getMdctnPdAtentInfoList03",
				"/getOdsnAtentInfoList03",
				"/getEfcyDplctInfoList03",
				"/getSeobangjeongPartitnAtentInfoList03"
		);
		for (String path : allPaths) {
			server.createContext(path, exchange -> writeResponse(exchange, 502, "Bad Gateway"));
		}
		server.start();

		try {
			MfdsDurProperties localProps = new MfdsDurProperties(
					"http://127.0.0.1:" + server.getAddress().getPort(),
					"test-dur-key%2Bencoded",
					2000,
					3500,
					168
			);
			MfdsDurClient client = new MfdsDurClient(localProps);

			assertThatThrownBy(() -> client.fetchSafetyBundleByItemSeq("202106092"))
					.isInstanceOf(BusinessException.class)
					.extracting("errorCode")
					.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		} finally {
			server.stop(0);
		}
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

	@Test
	@DisplayName("Base64 특수문자(+, /, =)가 포함된 Encoding/Decoding serviceKey 입력 모두 정확히 1회 퍼센트 인코딩해 전송한다")
	void encodesBase64ServiceKeyExactlyOnce() {
		String emptyJson = """
				{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},"body":{"totalCount":0,"items":[]}}
				""";
		for (String rawKey : new String[]{"abc+def/ghi==", "abc%2Bdef%2Fghi%3D%3D"}) {
			MfdsDurProperties props = new MfdsDurProperties(
					"https://apis.data.go.kr/1471000/DURPrdlstInfoService03",
					rawKey,
					2000,
					3500,
					168
			);
			RestClient.Builder builder = RestClient.builder();
			MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
			MfdsDurClient client = new MfdsDurClient(props, builder);

			mockServer.expect(requestTo(Matchers.allOf(
							Matchers.containsString("serviceKey=abc%2Bdef%2Fghi%3D%3D"),
							Matchers.not(Matchers.containsString("%252B"))
					)))
					.andRespond(withSuccess(emptyJson, MediaType.APPLICATION_JSON));

			client.getDurProductInfoList("202106092", null, 1, 10);
			mockServer.verify();
		}
	}

	private static void writeResponse(HttpExchange exchange, int statusCode, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
		exchange.sendResponseHeaders(statusCode, bytes.length);
		try (OutputStream os = exchange.getResponseBody()) {
			os.write(bytes);
		}
	}
}
