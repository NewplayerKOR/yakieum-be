package com.yakieum.domain.drug.client;

import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식약처 공공데이터 OpenAPI 클라이언트(허가정보·e약은요·DUR·낱알식별)가 공통으로 사용하는
 * 인증키 정규화, HTTP 클라이언트 구성 및 다형성 JSON 응답 파싱 유틸리티이다.
 * 공공데이터포털 게이트웨이의 비일관적인 응답 형식과 오류 포맷을 단일 규격으로 흡수하여
 * 외부 장애를 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}로 격리한다.
 */
public final class MfdsResponseSupport {

	// 공공데이터포털 표준 응답 코드("00": 정상, "03": 데이터 없음)와 타임아웃 미설정 시 기본값이다.
	private static final String RESULT_CODE_OK = "00";
	private static final String RESULT_CODE_NO_DATA = "03";
	private static final int DEFAULT_CONNECT_TIMEOUT_MS = 2000;
	private static final int DEFAULT_READ_TIMEOUT_MS = 3500;

	private MfdsResponseSupport() {
	}

	/**
	 * 공공데이터포털의 Encoding 인증키와 Decoding 인증키 중 어떤 형태를 입력하더라도
	 * 이중 Percent-Encoding을 방지하기 위해 원문(Decoded) 형태로 정규화한다.
	 * {@code URLDecoder.decode}는 Base64 키의 리터럴 {@code '+'}를 공백으로 손상시키므로,
	 * {@code %XX} 시퀀스만 디코딩하여 원문 특수문자를 보존하는 {@link UriUtils#decode}를 사용한다.
	 *
	 * @param rawServiceKey 설정에서 주입된 원본 인증키({@code null}이면 빈 문자열을 반환한다)
	 * @return 퍼센트 인코딩이 해제된 정규화 인증키 문자열
	 */
	public static String normalizeServiceKey(String rawServiceKey) {
		if (rawServiceKey == null) {
			return "";
		}
		String trimmed = rawServiceKey.trim();
		if (trimmed.contains("%")) {
			try {
				return UriUtils.decode(trimmed, StandardCharsets.UTF_8);
			} catch (IllegalArgumentException ignored) {
				// 유효하지 않은 퍼센트 시퀀스가 섞인 비표준 키는 예외를 전파하지 않고 원문을 유지한다.
				return trimmed;
			}
		}
		return trimmed;
	}

	/**
	 * HTTP/2 및 Keep-Alive 커넥션 풀이 활성화된 {@link JdkClientHttpRequestFactory} 기반
	 * {@link RestClient.Builder}를 생성한다.
	 *
	 * @param connectTimeoutMs 연결 타임아웃(밀리초, 0 이하이면 기본값 2000ms를 적용한다)
	 * @param readTimeoutMs 응답 읽기 타임아웃(밀리초, 0 이하이면 기본값 3500ms를 적용한다)
	 * @return 타임아웃과 HTTP/2 전송 계층이 구성된 {@link RestClient.Builder}
	 */
	public static RestClient.Builder createRestClientBuilder(int connectTimeoutMs, int readTimeoutMs) {
		return RestClient.builder().requestFactory(createRequestFactory(connectTimeoutMs, readTimeoutMs));
	}

	static JdkClientHttpRequestFactory createRequestFactory(int connectTimeoutMs, int readTimeoutMs) {
		// 타임아웃이 0 이하로 전달되면 기본 타임아웃으로 보정해 무한 대기를 방지한다.
		int effectiveConnectTimeout = connectTimeoutMs > 0 ? connectTimeoutMs : DEFAULT_CONNECT_TIMEOUT_MS;
		int effectiveReadTimeout = readTimeoutMs > 0 ? readTimeoutMs : DEFAULT_READ_TIMEOUT_MS;
		HttpClient httpClient = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_2)
				.connectTimeout(Duration.ofMillis(effectiveConnectTimeout))
				.followRedirects(HttpClient.Redirect.NORMAL)
				.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(Duration.ofMillis(effectiveReadTimeout));
		return requestFactory;
	}

	/**
	 * 공공데이터포털 OpenAPI JSON 응답의 {@code header.resultCode} 검증 및 다형성 {@code body.items} 파싱을 수행한다.
	 * {@code body.items}가 JSON Array, {@code {"item":[...]}}, {@code {"item":{...}}}, 빈 문자열({@code ""})
	 * 중 어떤 형태여도 일관된 목록으로 정규화한다.
	 * 공공데이터포털 게이트웨이가 {@code type=json} 요청에 XML 오류 문서를 반환하면
	 * JSON 파싱 단계에서 {@link JacksonException}이 발생하며, 이 역시 외부 API 오류로 통합 변환한다.
	 *
	 * @param jsonMapper JSON 트리 파싱과 DTO 역직렬화에 사용할 {@link JsonMapper}
	 * @param rawJson 외부 API가 반환한 원본 응답 문자열
	 * @param itemType 개별 항목을 매핑할 대상 DTO 클래스
	 * @param <T> 항목 DTO 타입
	 * @return 전체 건수와 정규화된 항목 목록을 담은 {@link MfdsPageResult}
	 * @throws BusinessException 빈 응답, XML·비표준 게이트웨이 오류, 오류 {@code resultCode}, {@code body} 누락 시
	 *                           {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public static <T> MfdsPageResult<T> parseItems(
			JsonMapper jsonMapper,
			String rawJson,
			Class<T> itemType
	) {
		if (rawJson == null || rawJson.isBlank()) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
		try {
			// 1. JSON 루트 객체와 header/body 노드의 기본 구조를 확인한다.
			JsonNode root = jsonMapper.readTree(rawJson);
			if (root == null || !root.isObject()) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}

			JsonNode header = root.path("header");
			boolean hasHeader = !header.isMissingNode() && !header.isNull();
			if (hasHeader && !header.isObject()) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}
			String rawResultCode = hasHeader ? header.path("resultCode").asString("") : null;

			// 2. header.resultCode와 body 존재 여부를 검증하며, 무데이터("03")는 빈 결과로 폴백한다.
			JsonNode body = root.path("body");
			boolean hasBodyObject = !body.isMissingNode() && !body.isNull() && body.isObject();
			if (isNoDataOrValidateEnvelope(hasHeader, rawResultCode, hasBodyObject)) {
				return MfdsPageResult.empty();
			}

			// 3. 다형성 body.items와 totalCount를 추출한다.
			List<T> items = extractItems(jsonMapper, body.path("items"), itemType);
			int totalCount = extractTotalCount(body.path("totalCount"), items.size());
			return new MfdsPageResult<>(totalCount, items);
		} catch (BusinessException ex) {
			throw ex;
		} catch (JacksonException ex) {
			// 게이트웨이가 XML 오류 문서(<OpenAPI_ServiceResponse> 등)나 비정상 JSON을 반환한 경우를 격리한다.
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	/**
	 * 식약처 OpenAPI 응답 헤더({@code resultCode}) 및 본문({@code body}) 존재 여부를 공용 검증한다.
	 * 정상 무데이터 응답({@code resultCode="03"})인 경우에만 {@code true}를 반환하여 {@code body} 부재를 허용한다.
	 * {@code header}·{@code body} 동시 누락, {@code resultCode} 누락 또는 오류 코드,
	 * {@code body} 객체가 빠진 비표준 게이트웨이 JSON 오류는 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다.
	 *
	 * @param hasHeader 응답에 {@code header} 객체가 존재하는지 여부
	 * @param rawResultCode {@code header.resultCode} 원문 문자열({@code hasHeader}가 {@code false}이면 {@code null}을 허용한다)
	 * @param hasBodyObject 응답에 {@code body} 객체가 존재하는지 여부
	 * @return 정상 무데이터({@code "03"})이면 {@code true}, 정상 본문 파싱을 계속해야 하면 {@code false}
	 * @throws BusinessException 오류 코드 또는 비표준 응답 구조가 감지되면 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	static boolean isNoDataOrValidateEnvelope(
			boolean hasHeader,
			String rawResultCode,
			boolean hasBodyObject
	) {
		if (hasHeader) {
			String resultCode = rawResultCode == null ? "" : rawResultCode.trim();
			if (resultCode.isEmpty()) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}
			if (RESULT_CODE_NO_DATA.equals(resultCode)) {
				return true;
			}
			if (!RESULT_CODE_OK.equals(resultCode)) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}
		}
		if (!hasBodyObject) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
		return false;
	}

	// 공공데이터포털 XML-to-JSON 게이트웨이는 건수에 따라 items를 배열, {"item":...}, 단건 객체, 빈 문자열로
	// 다르게 직렬화하므로 모든 다형성 표현을 단일 불변 목록으로 정규화한다.
	private static <T> List<T> extractItems(
			JsonMapper jsonMapper,
			JsonNode itemsNode,
			Class<T> itemType
	) throws JacksonException {
		if (itemsNode == null || itemsNode.isMissingNode() || itemsNode.isNull() || itemsNode.isString()) {
			return List.of();
		}
		if (itemsNode.isArray()) {
			return convertArray(jsonMapper, itemsNode, itemType);
		}
		if (itemsNode.isObject()) {
			if (itemsNode.has("item")) {
				JsonNode innerItem = itemsNode.get("item");
				if (innerItem == null || innerItem.isNull() || innerItem.isString()) {
					return List.of();
				}
				if (innerItem.isArray()) {
					return convertArray(jsonMapper, innerItem, itemType);
				}
				if (innerItem.isObject() && !innerItem.isEmpty()) {
					return List.of(jsonMapper.treeToValue(innerItem, itemType));
				}
				return List.of();
			}
			if (itemsNode.isEmpty()) {
				return List.of();
			}
			return List.of(jsonMapper.treeToValue(itemsNode, itemType));
		}
		return List.of();
	}

	private static <T> List<T> convertArray(
			JsonMapper jsonMapper,
			JsonNode arrayNode,
			Class<T> itemType
	) throws JacksonException {
		List<T> items = new ArrayList<>(arrayNode.size());
		for (JsonNode element : arrayNode) {
			if (element != null && element.isObject() && !element.isEmpty()) {
				items.add(jsonMapper.treeToValue(element, itemType));
			}
		}
		return List.copyOf(items);
	}

	// 일부 식약처 오퍼레이션은 totalCount를 숫자 대신 문자열로 내려주거나 생략하므로 파싱 실패 시 항목 수로 폴백한다.
	private static int extractTotalCount(JsonNode totalCountNode, int fallbackSize) {
		if (totalCountNode == null || totalCountNode.isMissingNode() || totalCountNode.isNull()) {
			return fallbackSize;
		}
		if (totalCountNode.isNumber()) {
			return totalCountNode.asInt(fallbackSize);
		}
		if (totalCountNode.isString()) {
			String text = totalCountNode.asString("").trim();
			if (!text.isEmpty()) {
				try {
					return Integer.parseInt(text);
				} catch (NumberFormatException ignored) {
					return fallbackSize;
				}
			}
		}
		return fallbackSize;
	}

	/**
	 * 다형성 JSON 파싱을 거친 식약처 OpenAPI 공용 페이지 결과 레코드이다.
	 *
	 * @param totalCount 외부 API가 보고한 전체 건수(누락 시 {@code items.size()}로 보정한다)
	 * @param items 현재 페이지에서 파싱된 항목 불변 목록
	 * @param <T> 항목 DTO 타입
	 */
	public record MfdsPageResult<T>(
			int totalCount,
			List<T> items
	) {

		public static <T> MfdsPageResult<T> empty() {
			return new MfdsPageResult<>(0, List.of());
		}
	}
}
