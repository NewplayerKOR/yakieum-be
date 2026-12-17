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
 * 식약처 의약품 낱알식별정보 OpenAPI({@code MdcinGrnIdntfcInfoService03}/{@code 01}) 실연동 클라이언트이다.
 * {@code mfds.pill-identification.enabled=true}일 때만 Bean으로 등록되며,
 * {@code baseUrl}의 서비스 버전을 동적으로 해석해 실시간 낱알 검색과 로컬 카탈로그 페이지 동기화를 수행한다.
 */
@Component
@ConditionalOnProperty(prefix = "mfds.pill-identification", name = "enabled", havingValue = "true")
public class MfdsPillIdentificationClient implements PillIdentificationClient {

	private static final String DEFAULT_OPERATION_PREFIX = "/getMdcinGrnIdntfcInfoList";
	private static final String DEFAULT_VERSION_SUFFIX = "03";
	// baseUrl 말미의 서비스 버전 숫자(예: Service03 -> 03)를 추출하는 패턴이다.
	private static final Pattern SERVICE_VERSION_PATTERN =
			Pattern.compile("MdcinGrnIdntfcInfoService(\\d+)$", Pattern.CASE_INSENSITIVE);
	private static final String RESPONSE_TYPE_JSON = "json";

	private final MfdsPillIdentificationProperties properties;
	// 실시간 검색용(짧은 읽기 타임아웃)과 카탈로그 대량 동기화용(확장 읽기 타임아웃) RestClient를 분리 유지한다.
	private final RestClient restClient;
	private final RestClient syncRestClient;
	private final JsonMapper jsonMapper;

	/**
	 * 운영 기본 생성자로, 실시간 검색용과 대량 동기화용 읽기 타임아웃이 분리된 {@link RestClient}를 구성한다.
	 *
	 * @param properties 식약처 낱알식별 연동 및 동기화 설정 프로퍼티
	 * @param jsonMapper 다형성 JSON 응답 파싱에 사용할 {@link JsonMapper}
	 */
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

	/**
	 * 테스트에서 단일 {@link RestClient.Builder}를 실시간 검색과 동기화 클라이언트에 공통 주입할 때 사용한다.
	 *
	 * @param properties 식약처 낱알식별 설정 프로퍼티
	 * @param restClientBuilder 모의 서버 등이 바인딩된 {@link RestClient.Builder}
	 * @param jsonMapper JSON 응답 파싱에 사용할 {@link JsonMapper}
	 */
	public MfdsPillIdentificationClient(
			MfdsPillIdentificationProperties properties,
			RestClient.Builder restClientBuilder,
			JsonMapper jsonMapper
	) {
		this(properties, restClientBuilder, restClientBuilder, jsonMapper);
	}

	/**
	 * 실시간 검색용과 동기화용 {@link RestClient.Builder}를 각각 주입받아 클라이언트를 초기화한다.
	 *
	 * @param properties 식약처 낱알식별 설정 프로퍼티
	 * @param restClientBuilder 실시간 검색용 {@link RestClient.Builder}
	 * @param syncRestClientBuilder 카탈로그 동기화용 {@link RestClient.Builder}
	 * @param jsonMapper JSON 응답 파싱에 사용할 {@link JsonMapper}
	 */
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

	/**
	 * 모양, 색상, 앞면·뒷면 각인 조건으로 식약처 낱알식별 OpenAPI를 실시간 조회하여 0-based 페이지 응답으로 반환한다.
	 * 외부 통신·응답 파싱 오류는 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}로 격리한다.
	 *
	 * @param shape 의약품 모양 필터({@code null}·공백이면 조건에서 제외한다)
	 * @param color 의약품 주색상 필터({@code null}·공백이면 조건에서 제외한다)
	 * @param printFront 앞면 식별표시 필터({@code null}·공백이면 조건에서 제외한다)
	 * @param printBack 뒷면 식별표시 필터({@code null}·공백이면 조건에서 제외한다)
	 * @param page 0부터 시작하는 페이지 인덱스(외부 API에는 1-based {@code page + 1}로 전송한다)
	 * @param size 페이지당 조회 건수
	 * @return 낱알 후보 목록과 페이징 메타데이터가 담긴 {@link PageResponse}
	 * @throws BusinessException 외부 API 호출 실패 또는 응답 파싱 오류 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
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
			// 외부 응답의 totalCount가 누락되거나 실제 수신 건수보다 작을 수 있어 items 크기를 하한선으로 보정한다.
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
	 * 로컬 카탈로그 동기화 배치를 위해 식약처 낱알 마스터의 지정 페이지(1-based {@code pageNo})를 조회한다.
	 * 대량 페이지 응답 지연을 수용하도록 {@code syncRestClient}를 사용하며,
	 * {@code pageNo}는 최소 1로, {@code numOfRows}는 1~{@value MfdsPillIdentificationProperties#MAX_SYNC_PAGE_SIZE} 범위로 보정한다.
	 *
	 * @param pageNo 1부터 시작하는 식약처 페이지 번호(1 미만이면 1로 보정한다)
	 * @param numOfRows 페이지당 요청 건수(1~100 범위로 제한한다)
	 * @return 전체 건수와 해당 페이지 낱알 항목 목록을 담은 {@link MfdsPageResult}
	 * @throws BusinessException 외부 API 호출 실패 또는 응답 파싱 오류 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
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
	 * {@code baseUrl}에서 서비스 버전 접미사(예: {@code Service03} → {@code List03}, {@code Service01} → {@code List01})를
	 * 동적으로 해석해 전체 엔드포인트 URL을 조합한다.
	 * 이미 오퍼레이션 경로가 포함된 URL은 그대로 반환하고, 버전 숫자가 없는 커스텀 URL은 기본 접미사({@code 03})를 붙인다.
	 *
	 * @param rawBaseUrl 설정된 낱알식별 API 기본 URL
	 * @return 오퍼레이션 경로까지 결합된 완전한 엔드포인트 URL
	 * @throws BusinessException {@code rawBaseUrl}이 비어 있으면 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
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

	// Spring Framework 7의 UriComponentsBuilder 일반 .queryParam(name, value).encode()는 Type.QUERY_PARAM으로 동작해
	// Base64 인증키의 '+'와 '/'를 인코딩하지 않아 apis.data.go.kr HTTP 403 오류를 유발한다.
	// 따라서 serviceKey와 각인 검색어(예: "5/10+A")를 URI Template 변수({name})로 두고 .encode().buildAndExpand()로
	// 확장하여 Type.URI 규칙으로 '+', '/', '='가 정확히 1회 Percent-Encoding되도록 보장한다.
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

	// buildIdentifyUri와 동일하게 serviceKey를 URI Template 변수로 확장해 Type.URI 규칙으로 정확히 1회 Percent-Encoding한다.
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
