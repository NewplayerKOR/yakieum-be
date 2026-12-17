package com.yakieum.domain.drug.client;

import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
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
 * 식약처 '의약품안전사용서비스(DUR)품목정보({@code DURPrdlstInfoService03})' OpenAPI 호출 클라이언트이다.
 * 식약처 3종 API 체계(허가정보·e약은요·DUR) 중 복약 안전성 경고(병용금기 및 단일 품목 주의 7종) 데이터를 담당한다.
 * {@code @HttpExchange} 프록시가 {@code RestClient}의 {@code DefaultUriBuilderFactory}를 통해
 * {@code @RequestParam}을 URI Template 변수로 확장하여 1회 Percent-Encoding하므로,
 * 호출 전 {@link MfdsResponseSupport#normalizeServiceKey}로 인증키를 원문 정규화하여 이중 인코딩을 방지한다.
 */
@Slf4j
@Component
public class MfdsDurClient {

	private static final String RESPONSE_TYPE_JSON = "json";
	// 병용금기는 한 품목에 다수 쌍이 연결될 수 있어 100건, 단일 품목 규칙 7종은 통상 소수 건이므로 10건으로 차등 조회한다.
	static final int CONCOMITANT_BUNDLE_PAGE_SIZE = 100;
	static final int SINGLE_RULE_BUNDLE_PAGE_SIZE = 10;
	private static final int TOTAL_BUNDLE_OPERATIONS = 8;

	private final MfdsDurProperties properties;
	private final MfdsDurApi mfdsDurApi;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	/**
	 * 운영 기본 생성자로, 프로퍼티의 타임아웃이 적용된 HTTP/2 {@link RestClient} 기반 {@link MfdsDurApi} 프록시를 생성한다.
	 *
	 * @param properties 식약처 DUR OpenAPI 연동 설정 프로퍼티
	 */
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

	/**
	 * 테스트에서 {@code MockRestServiceServer}가 바인딩된 {@link RestClient.Builder}를 주입해 프록시를 생성한다.
	 *
	 * @param properties 식약처 DUR OpenAPI 연동 설정 프로퍼티
	 * @param restClientBuilder 외부 호출에 사용할 {@link RestClient.Builder}
	 */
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

	/**
	 * DUR 기본 품목정보({@code getDurPrdlstInfoList03})를 품목기준코드 또는 제품명으로 조회한다.
	 */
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

	/**
	 * 병용금기 품목정보({@code getUsjntTabooInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 특정연령대금기 품목정보({@code getSpcifyAgrdeTabooInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 임부금기 품목정보({@code getPwnmTabooInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 용량주의 품목정보({@code getCpctyAtentInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 투여기간주의 품목정보({@code getMdctnPdAtentInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 노인주의 품목정보({@code getOdsnAtentInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 효능군중복 품목정보({@code getEfcyDplctInfoList03})를 조건별로 조회한다.
	 */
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

	/**
	 * 서방정분할주의 품목정보({@code getSeobangjeongPartitnAtentInfoList03})를 조건별로 조회한다.
	 */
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
	 * 품목기준코드({@code itemSeq}) 기준으로 DUR 임상 안전성 8종 정보를 Virtual Thread로 완전 병렬 일괄 조회한다.
	 * 병용금기는 {@code numOfRows=100}, 단일 품목 규칙 7종은 {@code numOfRows=10}으로 차등 조회한다.
	 * 일부 오퍼레이션(1~7종) 실패 시 성공 항목만 보존하고 실패 슬롯은 빈 목록으로 채우는 Partial Fallback을 적용하며,
	 * 8종 전원 실패 시에만 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR} 예외를 발생시킨다.
	 *
	 * @param itemSeq 조회 대상 의약품의 식약처 품목기준코드
	 * @return 8종 안전성 규칙 목록이 카테고리별로 담긴 {@link DurSafetyBundle}
	 * @throws BusinessException 8종 오퍼레이션이 모두 실패하면 {@link ErrorCode#DRUG_EXTERNAL_API_ERROR}를 발생시킨다
	 */
	public DurSafetyBundle fetchSafetyBundleByItemSeq(String itemSeq) {
		// 1. Virtual Thread 실행기로 DUR 안전성 8종 오퍼레이션을 동시에 제출한다.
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

			// 2. 8종 비동기 호출 결과를 수집하고 부분 실패 건수를 집계한다.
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

			// 3. 8종이 전원 실패한 경우에만 외부 API 장애로 승격하고, 부분 성공 시 성공 슬롯을 반환한다.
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

	// 개별 오퍼레이션 장애가 나머지 7종 결과 수집을 중단시키지 않도록 경고 로그만 남기고 실패 슬롯으로 반환한다.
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
			// 스레드 인터럽트 플래그를 복원하고 해당 슬롯을 실패로 처리해 Partial Fallback 흐름을 유지한다.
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

	// @HttpExchange가 반환한 원본 JSON 문자열을 다형성 파서로 정규화하고, 통신·상태 예외를 외부 API 오류로 격리한다.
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
