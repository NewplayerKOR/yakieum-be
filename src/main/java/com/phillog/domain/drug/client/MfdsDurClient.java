package com.phillog.domain.drug.client;

import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식약처 '의약품안전사용서비스(DUR)품목정보(DURPrdlstInfoService03)' OpenAPI 호출 클라이언트.
 */
@Component
public class MfdsDurClient {

	private static final String RESPONSE_TYPE_JSON = "json";
	private static final int DEFAULT_BUNDLE_PAGE_SIZE = 100;

	private final MfdsDurProperties properties;
	private final MfdsDurApi mfdsDurApi;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Autowired
	public MfdsDurClient(MfdsDurProperties properties) {
		this(
				properties,
				MfdsResponseSupport.createRestClientBuilder(
						properties.connectTimeoutMs(),
						properties.readTimeoutMs()
				)
		);
	}

	public MfdsDurClient(MfdsDurProperties properties, RestClient.Builder restClientBuilder) {
		this.properties = properties;
		RestClient restClient = restClientBuilder
				.baseUrl(properties.baseUrl())
				.build();
		HttpServiceProxyFactory proxyFactory = HttpServiceProxyFactory
				.builderFor(RestClientAdapter.create(restClient))
				.build();
		this.mfdsDurApi = proxyFactory.createClient(MfdsDurApi.class);
	}

	public MfdsPageResult<MfdsDurItem> getDurProductInfoList(
			String itemSeq,
			String itemName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getDurProductInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getConcomitantContraindications(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getUsjntTabooInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getAgeTaboos(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getSpcifyAgrdeTabooInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getPregnancyTaboos(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getPwnmTabooInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getDosageCautions(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getCpctyAtentInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getDurationCautions(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getMdctnPdAtentInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getElderlyCautions(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getOdsnAtentInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getEfficacyDuplications(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getEfcyDplctInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	public MfdsPageResult<MfdsDurItem> getSplitCautions(
			String itemSeq,
			String itemName,
			String ingrCode,
			String typeName,
			int pageNo,
			int numOfRows
	) {
		String key = normalizedKey();
		return execute(() -> mfdsDurApi.getSeobangjeongPartitnAtentInfoList(
				key, pageNo, numOfRows, itemSeq, itemName, ingrCode, typeName, RESPONSE_TYPE_JSON
		));
	}

	/**
	 * 품목기준코드(itemSeq) 기준으로 DUR 임상 안전성 8종 정보를 일괄 조회한다.
	 */
	public DurSafetyBundle fetchSafetyBundleByItemSeq(String itemSeq) {
		List<MfdsDurItem> concomitant = getConcomitantContraindications(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> age = getAgeTaboos(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> pregnancy = getPregnancyTaboos(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> dosage = getDosageCautions(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> duration = getDurationCautions(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> elderly = getElderlyCautions(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> efficacy = getEfficacyDuplications(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		List<MfdsDurItem> split = getSplitCautions(
				itemSeq, null, null, null, 1, DEFAULT_BUNDLE_PAGE_SIZE
		).items();
		return new DurSafetyBundle(
				concomitant,
				age,
				pregnancy,
				dosage,
				duration,
				elderly,
				efficacy,
				split
		);
	}

	private String normalizedKey() {
		return MfdsResponseSupport.normalizeServiceKey(properties.serviceKey());
	}

	private MfdsPageResult<MfdsDurItem> execute(Supplier<String> requestCall) {
		try {
			String rawJson = requestCall.get();
			return MfdsResponseSupport.parseItems(jsonMapper, rawJson, MfdsDurItem.class);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalStateException ex) {
			throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
		}
	}
}
