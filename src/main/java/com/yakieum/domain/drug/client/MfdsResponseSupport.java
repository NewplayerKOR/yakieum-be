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
 * 식약처 공공데이터 OpenAPI 공용 응답 파싱, 인증키 정규화 및 타임아웃 설정 유틸리티.
 */
public final class MfdsResponseSupport {

	private static final String RESULT_CODE_OK = "00";
	private static final String RESULT_CODE_NO_DATA = "03";
	private static final int DEFAULT_CONNECT_TIMEOUT_MS = 2000;
	private static final int DEFAULT_READ_TIMEOUT_MS = 3500;

	private MfdsResponseSupport() {
	}

	/**
	 * Encoding/Decoding 인증키 어느 형태를 입력하더라도 이중 인코딩을 방지하기 위해 디코딩 정규화한다.
	 * URLDecoder와 달리 UriUtils.decode를 사용해 리터럴 '+'가 공백으로 변조되지 않도록 보호한다.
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
				return trimmed;
			}
		}
		return trimmed;
	}

	/**
	 * HTTP/2 및 Keep-Alive 커넥션 풀이 활성화된 JdkClientHttpRequestFactory 기반 RestClient.Builder를 생성한다.
	 */
	public static RestClient.Builder createRestClientBuilder(int connectTimeoutMs, int readTimeoutMs) {
		return RestClient.builder().requestFactory(createRequestFactory(connectTimeoutMs, readTimeoutMs));
	}

	static JdkClientHttpRequestFactory createRequestFactory(int connectTimeoutMs, int readTimeoutMs) {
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
	 * 공공데이터포털 OpenAPI JSON 응답의 header.resultCode 검증 및 다형성 body.items 파싱을 수행한다.
	 * body.items가 JSON Array, {"item":[...]}, {"item":{...}}, 빈 문자열("") 등 어떤 형태여도 안전하게 변환한다.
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

			JsonNode body = root.path("body");
			boolean hasBodyObject = !body.isMissingNode() && !body.isNull() && body.isObject();
			if (isNoDataOrValidateEnvelope(hasHeader, rawResultCode, hasBodyObject)) {
				return MfdsPageResult.empty();
			}

			List<T> items = extractItems(jsonMapper, body.path("items"), itemType);
			int totalCount = extractTotalCount(body.path("totalCount"), items.size());
			return new MfdsPageResult<>(totalCount, items);
		} catch (BusinessException ex) {
			throw ex;
		} catch (JacksonException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	/**
	 * 식약처 OpenAPI 응답 헤더(resultCode) 및 본문(body) 존재 여부를 공용 검증한다.
	 * 정상 무데이터 응답(resultCode="03")인 경우에만 {@code true}를 반환하고,
	 * header·body 동시 누락, resultCode 누락·오류, body 부재 비표준 JSON은 {@code DRUG_EXTERNAL_API_ERROR}를 발생시킨다.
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
	 * 다형성 JSON 파싱 공용 페이지 결과 래퍼.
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
