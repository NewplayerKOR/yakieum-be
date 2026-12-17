package com.yakieum.domain.drug.client;

import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitIngredientItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식약처 '의약품 제품 허가정보({@code DrugPrdtPrmsnInfoService08})' OpenAPI 호출 클라이언트이다.
 * 식약처 3종 API 체계(허가정보·e약은요·DUR) 중 전문의약품을 포함한 전체 허가 의약품의
 * 기본 목록, 허가 상세(성상·보관법·유효기간·XML 문서 원문), 주성분 목록 조회를 담당한다.
 * {@code @HttpExchange} 프록시와 {@code RestClient}의 {@code DefaultUriBuilderFactory}가
 * {@code @RequestParam}을 URI Template 변수로 확장해 1회 Percent-Encoding하므로,
 * 호출 전 {@link MfdsResponseSupport#normalizeServiceKey}로 인증키를 원문 정규화한다.
 */
@Component
public class MfdsPermitClient {

	private static final String RESPONSE_TYPE_JSON = "json";

	private final MfdsPermitProperties properties;
	private final MfdsPermitApi mfdsPermitApi;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	/**
	 * 운영 기본 생성자로, 프로퍼티의 타임아웃이 적용된 HTTP/2 {@link RestClient} 기반 {@link MfdsPermitApi} 프록시를 생성한다.
	 *
	 * @param properties 식약처 의약품 제품 허가정보 OpenAPI 연동 설정 프로퍼티
	 */
	@Autowired
	public MfdsPermitClient(MfdsPermitProperties properties) {
		this(
				properties,
				MfdsResponseSupport.createRestClientBuilder(
						properties.connectTimeoutMs(),
						properties.readTimeoutMs()
				)
		);
	}

	/**
	 * 테스트에서 {@code MockRestServiceServer}가 바인딩된 {@link RestClient.Builder}를 주입해 프록시를 생성한다.
	 *
	 * @param properties 식약처 의약품 제품 허가정보 OpenAPI 연동 설정 프로퍼티
	 * @param restClientBuilder 외부 호출에 사용할 {@link RestClient.Builder}
	 */
	public MfdsPermitClient(MfdsPermitProperties properties, RestClient.Builder restClientBuilder) {
		this.properties = properties;
		RestClient restClient = restClientBuilder
				.baseUrl(properties.baseUrl())
				.build();
		HttpServiceProxyFactory proxyFactory = HttpServiceProxyFactory
				.builderFor(RestClientAdapter.create(restClient))
				.build();
		this.mfdsPermitApi = proxyFactory.createClient(MfdsPermitApi.class);
	}

	/**
	 * 의약품 제품 허가 목록({@code getDrugPrdtPrmsnInq08})을 제품명 또는 품목기준코드로 검색한다.
	 *
	 * @param itemName 검색할 제품명({@code null} 허용)
	 * @param itemSeq 검색할 품목기준코드({@code null} 허용)
	 * @param pageNo 1부터 시작하는 식약처 페이지 번호
	 * @param numOfRows 페이지당 요청 건수
	 * @return 전체 건수와 허가 목록 항목이 담긴 {@link MfdsPageResult}
	 * @throws BusinessException 외부 API 오류 또는 비표준 응답 수신 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public MfdsPageResult<MfdsPermitListItem> searchPermitList(
			String itemName,
			String itemSeq,
			int pageNo,
			int numOfRows
	) {
		String serviceKey = MfdsResponseSupport.normalizeServiceKey(properties.serviceKey());
		return execute(
				() -> mfdsPermitApi.getPermitList(
						serviceKey,
						pageNo,
						numOfRows,
						itemName,
						itemSeq,
						RESPONSE_TYPE_JSON
				),
				MfdsPermitListItem.class
		);
	}

	/**
	 * 품목기준코드({@code itemSeq})로 의약품 제품 허가 상세({@code getDrugPrdtPrmsnDtlInq08})를 단건 조회한다.
	 *
	 * @param itemSeq 조회할 식약처 품목기준코드
	 * @return 일치하는 허가 상세 항목(데이터가 없으면 {@link Optional#empty()}를 반환한다)
	 * @throws BusinessException 외부 API 오류 또는 비표준 응답 수신 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public Optional<MfdsPermitDetailItem> findPermitDetailByItemSeq(String itemSeq) {
		String serviceKey = MfdsResponseSupport.normalizeServiceKey(properties.serviceKey());
		MfdsPageResult<MfdsPermitDetailItem> result = execute(
				() -> mfdsPermitApi.getPermitDetail(
						serviceKey,
						1,
						1,
						itemSeq,
						null,
						RESPONSE_TYPE_JSON
				),
				MfdsPermitDetailItem.class
		);
		return result.items().stream().findFirst();
	}

	/**
	 * 품목기준코드({@code itemSeq})로 의약품 제품 주성분 상세({@code getDrugPrdtMcpnDtlInq08}) 목록을 조회한다.
	 *
	 * @param itemSeq 조회할 식약처 품목기준코드
	 * @param pageNo 1부터 시작하는 식약처 페이지 번호
	 * @param numOfRows 페이지당 요청 건수
	 * @return 전체 건수와 주성분 상세 항목 목록이 담긴 {@link MfdsPageResult}
	 * @throws BusinessException 외부 API 오류 또는 비표준 응답 수신 시 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public MfdsPageResult<MfdsPermitIngredientItem> findMainIngredientsByItemSeq(
			String itemSeq,
			int pageNo,
			int numOfRows
	) {
		String serviceKey = MfdsResponseSupport.normalizeServiceKey(properties.serviceKey());
		return execute(
				() -> mfdsPermitApi.getMainIngredients(
						serviceKey,
						pageNo,
						numOfRows,
						itemSeq,
						null,
						RESPONSE_TYPE_JSON
				),
				MfdsPermitIngredientItem.class
		);
	}

	// @HttpExchange로 수신한 원본 JSON 문자열을 다형성 파서로 정규화하고, 통신·상태 예외를 외부 API 오류로 격리한다.
	private <T> MfdsPageResult<T> execute(Supplier<String> requestCall, Class<T> itemType) {
		try {
			String rawJson = requestCall.get();
			return MfdsResponseSupport.parseItems(jsonMapper, rawJson, itemType);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}
}
