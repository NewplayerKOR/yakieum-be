package com.phillog.domain.drug.client;

import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
@Component
public class MfdsDurClient {

	private static final String RESPONSE_TYPE_JSON = "json";
	static final int CONCOMITANT_BUNDLE_PAGE_SIZE = 100;
	static final int SINGLE_RULE_BUNDLE_PAGE_SIZE = 10;
	private static final int TOTAL_BUNDLE_OPERATIONS = 8;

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
	 * 품목기준코드(itemSeq) 기준으로 DUR 임상 안전성 8종 정보를 Virtual Thread로 완전 병렬 일괄 조회한다.
	 * 병용금기는 numOfRows=100, 단일 품목 규칙 7종은 numOfRows=10으로 차등 조회하며,
	 * 일부 오퍼레이션 실패 시 성공 항목만 보존(Partial Fallback)하고 8종 전원 실패 시에만 예외를 발생시킨다.
	 */
	public DurSafetyBundle fetchSafetyBundleByItemSeq(String itemSeq) {
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<BundleCallOutcome> concomitantFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getUsjntTabooInfoList03",
					() -> getConcomitantContraindications(itemSeq, null, null, null, 1, CONCOMITANT_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> ageFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getSpcifyAgrdeTabooInfoList03",
					() -> getAgeTaboos(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> pregnancyFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getPwnmTabooInfoList03",
					() -> getPregnancyTaboos(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> dosageFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getCpctyAtentInfoList03",
					() -> getDosageCautions(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> durationFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getMdctnPdAtentInfoList03",
					() -> getDurationCautions(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> elderlyFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getOdsnAtentInfoList03",
					() -> getElderlyCautions(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> efficacyFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getEfcyDplctInfoList03",
					() -> getEfficacyDuplications(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));
			Future<BundleCallOutcome> splitFuture = executor.submit(() -> executeBundleCall(
					itemSeq,
					"getSeobangjeongPartitnAtentInfoList03",
					() -> getSplitCautions(itemSeq, null, null, null, 1, SINGLE_RULE_BUNDLE_PAGE_SIZE)
			));

			BundleCallOutcome concomitant = awaitBundleOutcome(concomitantFuture);
			BundleCallOutcome age = awaitBundleOutcome(ageFuture);
			BundleCallOutcome pregnancy = awaitBundleOutcome(pregnancyFuture);
			BundleCallOutcome dosage = awaitBundleOutcome(dosageFuture);
			BundleCallOutcome duration = awaitBundleOutcome(durationFuture);
			BundleCallOutcome elderly = awaitBundleOutcome(elderlyFuture);
			BundleCallOutcome efficacy = awaitBundleOutcome(efficacyFuture);
			BundleCallOutcome split = awaitBundleOutcome(splitFuture);

			long failureCount = Stream.of(
					concomitant, age, pregnancy, dosage, duration, elderly, efficacy, split
			).filter(BundleCallOutcome::failed).count();

			if (failureCount == TOTAL_BUNDLE_OPERATIONS) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}

			return new DurSafetyBundle(
					concomitant.items(),
					age.items(),
					pregnancy.items(),
					dosage.items(),
					duration.items(),
					elderly.items(),
					efficacy.items(),
					split.items()
			);
		}
	}

	private BundleCallOutcome executeBundleCall(
			String itemSeq,
			String operationName,
			Supplier<MfdsPageResult<MfdsDurItem>> callSupplier
	) {
		try {
			return new BundleCallOutcome(callSupplier.get().items(), false);
		} catch (Exception ex) {
			log.warn(
					"식약처 DUR 번들 오퍼레이션 부분 실패 — itemSeq={}, operation={}, reason={}",
					itemSeq,
					operationName,
					ex.getMessage()
			);
			return new BundleCallOutcome(List.of(), true);
		}
	}

	private BundleCallOutcome awaitBundleOutcome(Future<BundleCallOutcome> future) {
		try {
			return future.get();
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return new BundleCallOutcome(List.of(), true);
		} catch (ExecutionException ex) {
			return new BundleCallOutcome(List.of(), true);
		}
	}

	private record BundleCallOutcome(
			List<MfdsDurItem> items,
			boolean failed
	) {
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
