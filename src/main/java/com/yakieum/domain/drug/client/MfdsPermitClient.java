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
 * 식약처 '의약품 제품 허가정보(DrugPrdtPrmsnInfoService08)' OpenAPI 호출 클라이언트.
 */
@Component
public class MfdsPermitClient {

	private static final String RESPONSE_TYPE_JSON = "json";

	private final MfdsPermitProperties properties;
	private final MfdsPermitApi mfdsPermitApi;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();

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
	 * 의약품 제품 허가 목록(getDrugPrdtPrmsnInq08)을 제품명 또는 품목기준코드로 검색한다.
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
	 * 품목기준코드(itemSeq)로 의약품 제품 허가 상세(getDrugPrdtPrmsnDtlInq08)를 조회한다.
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
	 * 품목기준코드(itemSeq)로 의약품 제품 주성분 상세(getDrugPrdtMcpnDtlInq08)를 조회한다.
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
