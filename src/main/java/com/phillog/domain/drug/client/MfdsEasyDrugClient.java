package com.phillog.domain.drug.client;

import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.Body;
import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.Header;
import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Spring Framework 7 Declarative HTTP Client(@HttpExchange) 기반 식약처 'e약은요' API 호출 클라이언트.
 * 타임아웃 설정, 인증키 정규화, HTML 태그 정제 및 외부 장애 격리(DRUG_EXTERNAL_API_ERROR)를 담당한다.
 */
@Component
public class MfdsEasyDrugClient {

	private static final String RESPONSE_TYPE_JSON = "json";
	private static final String RESULT_CODE_OK = "00";
	private static final String RESULT_CODE_NO_DATA = "03";

	private final MfdsEasyDrugProperties properties;
	private final MfdsEasyDrugApi mfdsEasyDrugApi;

	@Autowired
	public MfdsEasyDrugClient(MfdsEasyDrugProperties properties) {
		this(properties, createConfiguredBuilder(properties));
	}

	public MfdsEasyDrugClient(MfdsEasyDrugProperties properties, RestClient.Builder restClientBuilder) {
		this.properties = properties;
		RestClient restClient = restClientBuilder
				.baseUrl(properties.baseUrl())
				.build();
		HttpServiceProxyFactory proxyFactory = HttpServiceProxyFactory
				.builderFor(RestClientAdapter.create(restClient))
				.build();
		this.mfdsEasyDrugApi = proxyFactory.createClient(MfdsEasyDrugApi.class);
	}

	/**
	 * 제품명(itemName)으로 식약처 e약은요 의약품 목록을 검색한다.
	 */
	public MfdsSearchResult searchByItemName(String keyword, int pageNo, int numOfRows) {
		MfdsEasyDrugApiResponse response = executeRequest(pageNo, numOfRows, keyword, null);
		return toSearchResult(response);
	}

	/**
	 * 품목기준코드(itemSeq)로 식약처 e약은요 단일 의약품 정보를 조회한다.
	 */
	public Optional<MfdsDrugItem> findByItemSeq(String itemSeq) {
		MfdsEasyDrugApiResponse response = executeRequest(1, 1, null, itemSeq);
		MfdsSearchResult result = toSearchResult(response);
		return result.items().stream().findFirst();
	}

	/**
	 * 공공데이터 문항 내 포함된 <p>, </p>, <br> 등의 HTML 태그를 평문으로 정제한다.
	 */
	public static String cleanHtmlText(String rawText) {
		if (rawText == null || rawText.isBlank()) {
			return null;
		}
		String cleaned = rawText
				.replaceAll("(?i)</p>\\s*<p[^>]*>", "\n")
				.replaceAll("(?i)<br\\s*/?>", "\n")
				.replaceAll("(?i)<[^>]+>", "")
				.replace("&nbsp;", " ")
				.replace("&lt;", "<")
				.replace("&gt;", ">")
				.replace("&amp;", "&")
				.replace("&quot;", "\"")
				.trim();
		return cleaned.isEmpty() ? null : cleaned;
	}

	/**
	 * 사용자가 Encoding 인증키 또는 Decoding 인증키 중 어떤 형태를 입력하더라도 이중 인코딩을 방지하기 위해 디코딩 정규화한다.
	 */
	static String normalizeServiceKey(String rawServiceKey) {
		if (rawServiceKey == null) {
			return "";
		}
		String trimmed = rawServiceKey.trim();
		if (trimmed.contains("%")) {
			try {
				return URLDecoder.decode(trimmed, StandardCharsets.UTF_8);
			} catch (IllegalArgumentException ignored) {
				return trimmed;
			}
		}
		return trimmed;
	}

	private MfdsEasyDrugApiResponse executeRequest(
			int pageNo,
			int numOfRows,
			String itemName,
			String itemSeq
	) {
		try {
			String serviceKey = normalizeServiceKey(properties.serviceKey());
			MfdsEasyDrugApiResponse response = mfdsEasyDrugApi.getEasyDrugList(
					serviceKey,
					pageNo,
					numOfRows,
					itemName,
					itemSeq,
					RESPONSE_TYPE_JSON
			);
			validateApiResponse(response);
			return response;
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	private void validateApiResponse(MfdsEasyDrugApiResponse response) {
		if (response == null) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
		Header header = response.header();
		if (header != null && header.resultCode() != null) {
			String code = header.resultCode().trim();
			if (!RESULT_CODE_OK.equals(code) && !RESULT_CODE_NO_DATA.equals(code)) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}
		}
	}

	private MfdsSearchResult toSearchResult(MfdsEasyDrugApiResponse response) {
		Body body = response.body();
		if (body == null || body.items() == null || body.items().isEmpty()) {
			return new MfdsSearchResult(0, List.of());
		}
		int totalCount = body.totalCount() != null ? body.totalCount() : body.items().size();
		return new MfdsSearchResult(totalCount, body.items());
	}

	private static RestClient.Builder createConfiguredBuilder(MfdsEasyDrugProperties properties) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		int connectTimeout = properties.connectTimeoutMs() > 0 ? properties.connectTimeoutMs() : 3000;
		int readTimeout = properties.readTimeoutMs() > 0 ? properties.readTimeoutMs() : 5000;
		requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeout));
		requestFactory.setReadTimeout(Duration.ofMillis(readTimeout));
		return RestClient.builder().requestFactory(requestFactory);
	}

	/**
	 * 식약처 OpenAPI 검색 결과 래퍼 레코드.
	 */
	public record MfdsSearchResult(
			int totalCount,
			List<MfdsDrugItem> items
	) {
	}
}
