package com.yakieum.domain.drug.client;

import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식약처 의약품 낱알식별정보 OpenAPI(MdcinGrnIdntfcInfoService03/01) 실연동 클라이언트.
 * baseUrl의 서비스 버전(03/01 등)을 동적으로 해석하여 엔드포인트 경로를 조합한다.
 */
@Component
@ConditionalOnProperty(prefix = "mfds.pill-identification", name = "enabled", havingValue = "true")
public class MfdsPillIdentificationClient implements PillIdentificationClient {

	private static final String DEFAULT_OPERATION_PREFIX = "/getMdcinGrnIdntfcInfoList";
	private static final String DEFAULT_VERSION_SUFFIX = "03";
	private static final Pattern SERVICE_VERSION_PATTERN =
			Pattern.compile("MdcinGrnIdntfcInfoService(\\d+)$", Pattern.CASE_INSENSITIVE);
	private static final String RESPONSE_TYPE_JSON = "json";

	private final MfdsPillIdentificationProperties properties;
	private final RestClient restClient;
	private final RestClient syncRestClient;
	private final JsonMapper jsonMapper;

	@Autowired
	public MfdsPillIdentificationClient(
			MfdsPillIdentificationProperties properties,
			JsonMapper jsonMapper
	) {
		this(
				properties,
				MfdsResponseSupport.createRestClientBuilder(
						properties.connectTimeoutMs(),
						properties.readTimeoutMs()
				),
				MfdsResponseSupport.createRestClientBuilder(
						properties.connectTimeoutMs(),
						properties.resolvedSyncReadTimeoutMs()
				),
				jsonMapper
		);
	}

	public MfdsPillIdentificationClient(
			MfdsPillIdentificationProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this(properties, restClientBuilder, restClientBuilder, jsonMapper);
	}

	public MfdsPillIdentificationClient(
			MfdsPillIdentificationProperties properties,
			RestClient.Builder restClientBuilder,
			RestClient.Builder syncRestClientBuilder,
			JsonMapper jsonMapper
	) {
		this.properties = properties;
		this.restClient = restClientBuilder.build();
		this.syncRestClient = syncRestClientBuilder.build();
		this.jsonMapper = jsonMapper;
	}

	@Override
	public PageResponse<PillIdentifyItemResponse> identify(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		try {
			URI requestUri = buildIdentifyUri(shape, color, printFront, printBack, page, size);
			String rawJson = restClient.get()
					.uri(requestUri)
					.retrieve()
					.body(String.class);

			MfdsPageResult<PillIdentifyItemResponse> parsed = MfdsResponseSupport.parseItems(
					jsonMapper,
					rawJson,
					PillIdentifyItemResponse.class
			);
			int totalElements = Math.max(parsed.totalCount(), parsed.items().size());
			int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
			boolean hasNext = (long) (page + 1) * size < totalElements;
			return new PageResponse<>(
					parsed.items(),
					page,
					size,
					totalElements,
					totalPages,
					hasNext
			);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	/**
	 * 로컬 카탈로그 동기화를 위해 식약처 낱알 마스터의 지정 페이지(1-based pageNo)를 조회한다.
	 */
	public MfdsPageResult<PillIdentifyItemResponse> fetchPage(int pageNo, int numOfRows) {
		int safePageNo = Math.max(pageNo, 1);
		int safeNumOfRows = Math.clamp(numOfRows, 1, MfdsPillIdentificationProperties.MAX_SYNC_PAGE_SIZE);
		try {
			URI requestUri = buildPageUri(safePageNo, safeNumOfRows);
			String rawJson = syncRestClient.get()
					.uri(requestUri)
					.retrieve()
					.body(String.class);
			return MfdsResponseSupport.parseItems(
					jsonMapper,
					rawJson,
					PillIdentifyItemResponse.class
			);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}

	/**
	 * baseUrl에서 서비스 버전 접미사(예: Service03 -> List03, Service01 -> List01)를 동적으로 해석한다.
	 */
	static String resolveEndpointUrl(String rawBaseUrl) {
		String baseUrl = rawBaseUrl == null ? "" : rawBaseUrl.trim();
		if (baseUrl.isEmpty()) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
		String normalizedBase = baseUrl.endsWith("/")
				? baseUrl.substring(0, baseUrl.length() - 1)
				: baseUrl;
		if (normalizedBase.contains(DEFAULT_OPERATION_PREFIX)) {
			return normalizedBase;
		}
		Matcher matcher = SERVICE_VERSION_PATTERN.matcher(normalizedBase);
		String versionSuffix = matcher.find() ? matcher.group(1) : DEFAULT_VERSION_SUFFIX;
		return normalizedBase + DEFAULT_OPERATION_PREFIX + versionSuffix;
	}

	private URI buildIdentifyUri(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		Map<String, Object> uriVariables = new LinkedHashMap<>();
		uriVariables.put("serviceKey", MfdsResponseSupport.normalizeServiceKey(properties.serviceKey()));

		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(resolveEndpointUrl(properties.baseUrl()))
				.queryParam("serviceKey", "{serviceKey}")
				.queryParam("pageNo", page + 1)
				.queryParam("numOfRows", size)
				.queryParam("type", RESPONSE_TYPE_JSON);

		if (shape != null && !shape.isBlank()) {
			builder.queryParam("drug_shape", "{drugShape}");
			uriVariables.put("drugShape", shape.trim());
		}
		if (color != null && !color.isBlank()) {
			builder.queryParam("color_class1", "{colorClass1}");
			uriVariables.put("colorClass1", color.trim());
		}
		if (printFront != null && !printFront.isBlank()) {
			builder.queryParam("print_front", "{printFront}");
			uriVariables.put("printFront", printFront.trim());
		}
		if (printBack != null && !printBack.isBlank()) {
			builder.queryParam("print_back", "{printBack}");
			uriVariables.put("printBack", printBack.trim());
		}
		return builder.encode().buildAndExpand(uriVariables).toUri();
	}

	private URI buildPageUri(int pageNo, int numOfRows) {
		return UriComponentsBuilder.fromUriString(resolveEndpointUrl(properties.baseUrl()))
				.queryParam("serviceKey", "{serviceKey}")
				.queryParam("pageNo", pageNo)
				.queryParam("numOfRows", numOfRows)
				.queryParam("type", RESPONSE_TYPE_JSON)
				.encode()
				.buildAndExpand(Map.of(
						"serviceKey",
						MfdsResponseSupport.normalizeServiceKey(properties.serviceKey())
				))
				.toUri();
	}
}
