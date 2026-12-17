package com.yakieum.domain.drug.client;

import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.Body;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.Header;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Spring Framework 7 Declarative HTTP Client({@code @HttpExchange}) 기반 식약처 'e약은요(의약품개요정보)' API 호출 클라이언트이다.
 * 식약처 3종 API 체계(허가정보·e약은요·DUR) 중 일반 사용자가 이해하기 쉬운 환자 친화적 복약 안내 문항 조회를 담당한다.
 * {@code @HttpExchange} 프록시와 {@code RestClient}의 {@code DefaultUriBuilderFactory}가 쿼리 파라미터를
 * 1회 Percent-Encoding하므로 호출 전 인증키를 원문 정규화하며, HTML 태그 정제와
 * 외부 장애 격리({@link ErrorCode#DRUG_EXTERNAL_API_ERROR})를 수행한다.
 */
@Component
public class MfdsEasyDrugClient {

	private static final String RESPONSE_TYPE_JSON = "json";

	private final MfdsEasyDrugProperties properties;
	private final MfdsEasyDrugApi mfdsEasyDrugApi;

	/**
	 * 운영 기본 생성자로, 프로퍼티의 타임아웃이 적용된 HTTP/2 {@link RestClient} 기반 {@link MfdsEasyDrugApi} 프록시를 생성한다.
	 *
	 * @param properties 식약처 e약은요 OpenAPI 연동 설정 프로퍼티
	 */
	@Autowired
	public MfdsEasyDrugClient(MfdsEasyDrugProperties properties) {
		this(properties, createConfiguredBuilder(properties));
	}

	/**
	 * 테스트에서 {@code MockRestServiceServer}가 바인딩된 {@link RestClient.Builder}를 주입해 프록시를 생성한다.
	 *
	 * @param properties 식약처 e약은요 OpenAPI 연동 설정 프로퍼티
	 * @param restClientBuilder 외부 호출에 사용할 {@link RestClient.Builder}
	 */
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
	 * 제품명({@code itemName})으로 식약처 e약은요 의약품 목록을 검색한다.
	 *
	 * @param keyword 검색할 제품명 키워드
	 * @param pageNo 1부터 시작하는 식약처 페이지 번호
	 * @param numOfRows 페이지당 요청 건수
	 * @return 전체 건수와 검색된 의약품 개요 목록(무데이터 응답이면 빈 결과를 반환한다)
	 * @throws BusinessException 외부 API 오류 또는 비표준 응답 수신 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public MfdsSearchResult searchByItemName(String keyword, int pageNo, int numOfRows) {
		MfdsEasyDrugApiResponse response = executeRequest(pageNo, numOfRows, keyword, null);
		return toSearchResult(response);
	}

	/**
	 * 품목기준코드({@code itemSeq})로 식약처 e약은요 단일 의약품 정보를 조회한다.
	 *
	 * @param itemSeq 조회할 식약처 품목기준코드
	 * @return 일치하는 의약품 개요 항목(데이터가 없으면 {@link Optional#empty()}를 반환한다)
	 * @throws BusinessException 외부 API 오류 또는 비표준 응답 수신 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public Optional<MfdsDrugItem> findByItemSeq(String itemSeq) {
		MfdsEasyDrugApiResponse response = executeRequest(1, 1, null, itemSeq);
		MfdsSearchResult result = toSearchResult(response);
		return result.items().stream().findFirst();
	}

	/**
	 * 공공데이터 문항 본문에 포함된 {@code <p>}, {@code </p>}, {@code <br>} 등의 HTML 태그와
	 * 주요 HTML 엔티티를 가독성 있는 평문으로 정제한다.
	 * 문단 구분을 보존하기 위해 문단 경계({@code </p><p>})와 {@code <br>}을 먼저 개행으로 치환한 뒤 잔여 태그를 제거한다.
	 *
	 * @param rawText HTML 태그가 포함될 수 있는 원문 문자열({@code null}·공백을 허용한다)
	 * @return 정제된 평문 텍스트(입력이 비어 있거나 정제 후 빈 문자열이면 {@code null}을 반환한다)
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
	 * 사용자가 Encoding 인증키 또는 Decoding 인증키 중 어떤 형태를 입력하더라도
	 * 이중 Percent-Encoding을 방지하기 위해 {@link MfdsResponseSupport#normalizeServiceKey}로 원문 정규화한다.
	 *
	 * @param rawServiceKey 설정에서 전달된 원본 인증키
	 * @return 퍼센트 인코딩이 해제된 정규화 인증키
	 */
	static String normalizeServiceKey(String rawServiceKey) {
		return MfdsResponseSupport.normalizeServiceKey(rawServiceKey);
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

	// e약은요 응답은 Jackson이 직접 역직렬화하므로 header.resultCode와 body 존재 여부를 공용 검증기로 확인해
	// 비표준 게이트웨이 오류 JSON({}, OpenAPI_ServiceResponse 등)이 빈 검색 결과로 오인되지 않도록 차단한다.
	private void validateApiResponse(MfdsEasyDrugApiResponse response) {
		if (response == null) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
		Header header = response.header();
		Body body = response.body();
		MfdsResponseSupport.isNoDataOrValidateEnvelope(
				header != null,
				header != null ? header.resultCode() : null,
				body != null
		);
	}

	// resultCode="03"(무데이터) 등 body나 items가 비어 있는 정상 응답을 빈 검색 결과로 정규화한다.
	private MfdsSearchResult toSearchResult(MfdsEasyDrugApiResponse response) {
		Body body = response.body();
		if (body == null || body.items() == null || body.items().isEmpty()) {
			return new MfdsSearchResult(0, List.of());
		}
		int totalCount = body.totalCount() != null ? body.totalCount() : body.items().size();
		return new MfdsSearchResult(totalCount, body.items());
	}

	private static RestClient.Builder createConfiguredBuilder(MfdsEasyDrugProperties properties) {
		return MfdsResponseSupport.createRestClientBuilder(
				properties.connectTimeoutMs(),
				properties.readTimeoutMs()
		);
	}

	/**
	 * 식약처 e약은요 OpenAPI 검색 결과를 전체 건수와 항목 목록으로 감싸는 레코드이다.
	 */
	public record MfdsSearchResult(
			int totalCount,
			List<MfdsDrugItem> items
	) {
	}
}
