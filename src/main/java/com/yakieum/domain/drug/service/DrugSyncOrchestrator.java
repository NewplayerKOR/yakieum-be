package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsDurClient;
import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsDurProperties;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient;
import com.yakieum.domain.drug.client.MfdsEasyDrugProperties;
import com.yakieum.domain.drug.client.MfdsPermitClient;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsPermitProperties;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.config.DrugSwrProperties;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.service.DrugSyncModels.FetchOutcome;
import com.yakieum.domain.drug.service.DrugSyncModels.Tier2FetchResult;
import com.yakieum.domain.drug.service.DrugSyncModels.Tier3FetchResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 식약처 OpenAPI(허가정보·e약은요·DUR) Tier 1~3 외부 병렬 동기화와 SWR 백그라운드 갱신을 조율하는 오케스트레이터이다.
 *
 * <p>외부 식약처 HTTP 호출(타임아웃 최대 수 초)을 실행하는 동안 DB 트랜잭션을 열지 않아 소형
 * {@code HikariCP(pool=5)} 커넥션 풀이 외부 지연으로 고갈되는 문제를 방지한다. 모든 외부 데이터 수집을
 * 완료한 뒤에만 별도 스프링 빈 경계인 {@link DrugCachePersistenceService}의 짧은 쓰기 트랜잭션에 병합·Upsert를 위임한다.
 */
@Slf4j
@Service
public class DrugSyncOrchestrator {

	private static final long DEFAULT_CACHE_TTL_HOURS = 168L;
	private static final String METRIC_MFDS_API_DURATION = "yakieum.mfds.api.duration";
	private static final String METRIC_SWR_REQUESTS = "yakieum.drug.swr.requests";
	private static final String METRIC_SWR_INFLIGHT = "yakieum.drug.swr.inflight";
	private static final String METRIC_SWR_PERMITS = "yakieum.drug.swr.permits.available";

	private final MfdsEasyDrugClient mfdsEasyDrugClient;
	private final MfdsPermitClient mfdsPermitClient;
	private final MfdsDurClient mfdsDurClient;
	private final MfdsEasyDrugProperties mfdsEasyDrugProperties;
	private final MfdsPermitProperties mfdsPermitProperties;
	private final MfdsDurProperties mfdsDurProperties;
	private final DrugCachePersistenceService persistenceService;
	private final ExecutorService drugSwrExecutor;
	private final Semaphore swrConcurrencyLimiter;
	private final MeterRegistry meterRegistry;
	private final Set<String> inFlightSwrItemSeqs = ConcurrentHashMap.newKeySet();

	/**
	 * 메트릭 레지스트리가 필요 없는 단위 테스트용 생성자이다.
	 */
	public DrugSyncOrchestrator(
			MfdsEasyDrugClient mfdsEasyDrugClient,
			MfdsPermitClient mfdsPermitClient,
			MfdsDurClient mfdsDurClient,
			MfdsEasyDrugProperties mfdsEasyDrugProperties,
			MfdsPermitProperties mfdsPermitProperties,
			MfdsDurProperties mfdsDurProperties,
			DrugCachePersistenceService persistenceService,
			@Qualifier("drugSwrExecutor") ExecutorService drugSwrExecutor,
			DrugSwrProperties drugSwrProperties
	) {
		this(
				mfdsEasyDrugClient,
				mfdsPermitClient,
				mfdsDurClient,
				mfdsEasyDrugProperties,
				mfdsPermitProperties,
				mfdsDurProperties,
				persistenceService,
				drugSwrExecutor,
				drugSwrProperties,
				(MeterRegistry) null
		);
	}

	/**
	 * 운영·통합 환경용 주 생성자이다.
	 * {@link MeterRegistry}가 주입되면 SWR 진행 중 작업 수와 잔여 동시성 퍼밋 수를 Prometheus Gauge로 등록한다.
	 */
	@Autowired
	public DrugSyncOrchestrator(
			MfdsEasyDrugClient mfdsEasyDrugClient,
			MfdsPermitClient mfdsPermitClient,
			MfdsDurClient mfdsDurClient,
			MfdsEasyDrugProperties mfdsEasyDrugProperties,
			MfdsPermitProperties mfdsPermitProperties,
			MfdsDurProperties mfdsDurProperties,
			DrugCachePersistenceService persistenceService,
			@Qualifier("drugSwrExecutor") ExecutorService drugSwrExecutor,
			DrugSwrProperties drugSwrProperties,
			ObjectProvider<MeterRegistry> meterRegistryProvider
	) {
		this(
				mfdsEasyDrugClient,
				mfdsPermitClient,
				mfdsDurClient,
				mfdsEasyDrugProperties,
				mfdsPermitProperties,
				mfdsDurProperties,
				persistenceService,
				drugSwrExecutor,
				drugSwrProperties,
				meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null
		);
	}

	private DrugSyncOrchestrator(
			MfdsEasyDrugClient mfdsEasyDrugClient,
			MfdsPermitClient mfdsPermitClient,
			MfdsDurClient mfdsDurClient,
			MfdsEasyDrugProperties mfdsEasyDrugProperties,
			MfdsPermitProperties mfdsPermitProperties,
			MfdsDurProperties mfdsDurProperties,
			DrugCachePersistenceService persistenceService,
			ExecutorService drugSwrExecutor,
			DrugSwrProperties drugSwrProperties,
			MeterRegistry meterRegistry
	) {
		this.mfdsEasyDrugClient = mfdsEasyDrugClient;
		this.mfdsPermitClient = mfdsPermitClient;
		this.mfdsDurClient = mfdsDurClient;
		this.mfdsEasyDrugProperties = mfdsEasyDrugProperties;
		this.mfdsPermitProperties = mfdsPermitProperties;
		this.mfdsDurProperties = mfdsDurProperties;
		this.persistenceService = persistenceService;
		this.drugSwrExecutor = drugSwrExecutor;
		int maxConcurrency = drugSwrProperties != null
				? drugSwrProperties.maxConcurrency()
				: DrugSwrProperties.DEFAULT_MAX_CONCURRENCY;
		this.swrConcurrencyLimiter = new Semaphore(maxConcurrency);
		this.meterRegistry = meterRegistry;
		if (meterRegistry != null) {
			Gauge.builder(METRIC_SWR_INFLIGHT, inFlightSwrItemSeqs, Set::size)
					.description("Number of in-flight drug SWR background refresh tasks")
					.register(meterRegistry);
			Gauge.builder(METRIC_SWR_PERMITS, swrConcurrencyLimiter, Semaphore::availablePermits)
					.description("Available concurrency permits for drug SWR background refresh")
					.register(meterRegistry);
		}
	}

	/**
	 * Tier 1 식약처 제품 허가 목록을 트랜잭션 외부에서 조회하고 호출 지연 메트릭을 기록한다.
	 */
	public MfdsPageResult<MfdsPermitListItem> searchPermitList(String keyword, int pageNo, int numOfRows) {
		Timer.Sample sample = startTimer();
		String outcome = "error";
		try {
			MfdsPageResult<MfdsPermitListItem> result = mfdsPermitClient.searchPermitList(keyword, null, pageNo, numOfRows);
			outcome = (result == null || result.items() == null || result.items().isEmpty()) ? "empty" : "success";
			return result;
		} finally {
			stopTimer(sample, "permit_list", outcome);
		}
	}

	/**
	 * Tier 3 의약품 상세 외부 병렬 동기화를 트랜잭션 밖에서 수행한다.
	 * Virtual Threads로 허가 상세·e약은요·(미캐시 시)DUR 8종 API를 동시 호출하고, 이미지가 비어 있으면
	 * 허가 목록 API로 누락 이미지를 보완한다.
	 */
	public Tier3FetchResult fetchTier3ExternalData(
			String itemSeq,
			boolean durPresent,
			String existingImageUrl
	) {
		FetchOutcome<MfdsPermitDetailItem> permitOutcome;
		FetchOutcome<MfdsDrugItem> easyOutcome;
		FetchOutcome<DurSafetyBundle> durOutcome;

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			CompletableFuture<FetchOutcome<MfdsPermitDetailItem>> permitFuture =
					CompletableFuture.supplyAsync(
							() -> fetch("permit_detail", () -> mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<MfdsDrugItem>> easyFuture =
					CompletableFuture.supplyAsync(
							() -> fetch("easy_drug", () -> mfdsEasyDrugClient.findByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = durPresent
					? CompletableFuture.completedFuture(FetchOutcome.empty())
					: CompletableFuture.supplyAsync(
							() -> fetch("dur_bundle", () -> Optional.ofNullable(
									mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq)
							)),
							executor
					);

			CompletableFuture.allOf(permitFuture, easyFuture, durFuture).join();
			permitOutcome = permitFuture.join();
			easyOutcome = easyFuture.join();
			durOutcome = durFuture.join();
		}

		String fallbackPermitImage = resolveMissingImageFromPermitList(
				itemSeq,
				permitOutcome.optionalValue().orElse(null),
				easyOutcome.optionalValue().orElse(null),
				existingImageUrl
		);

		return new Tier3FetchResult(permitOutcome, easyOutcome, durOutcome, fallbackPermitImage);
	}

	/**
	 * Tier 2 다건 후보 품목의 외부 병렬 조회를 트랜잭션 밖에서 수행한다.
	 * 품목별로 경량 허가 목록과 DUR 8종을 먼저 동시 조회하며, 허가 목록에서 찾지 못한 품목만 허가 상세·e약은요로 폴백한다.
	 */
	public Map<String, Tier2FetchResult> fetchTier2Batch(
			List<String> seqsNeedingSync,
			Set<String> existingDrugSeqs,
			Set<String> existingDurSeqs
	) {
		Map<String, Tier2FetchResult> fetchedBySeq = new LinkedHashMap<>();
		if (seqsNeedingSync == null || seqsNeedingSync.isEmpty()) {
			return fetchedBySeq;
		}
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			Map<String, CompletableFuture<Tier2FetchResult>> futures = new LinkedHashMap<>(seqsNeedingSync.size());
			for (String seq : seqsNeedingSync) {
				boolean needDrugSync = !existingDrugSeqs.contains(seq);
				boolean needDurSync = !existingDurSeqs.contains(seq);
				futures.put(
						seq,
						CompletableFuture.supplyAsync(
								() -> fetchTier2ExternalData(seq, needDrugSync, needDurSync),
								executor
						)
				);
			}
			CompletableFuture.allOf(futures.values().toArray(CompletableFuture[]::new)).join();
			for (Map.Entry<String, CompletableFuture<Tier2FetchResult>> entry : futures.entrySet()) {
				fetchedBySeq.put(entry.getKey(), entry.getValue().join());
			}
		}
		return fetchedBySeq;
	}

	/**
	 * 단건 DUR 안전성 번들을 트랜잭션 밖에서 best-effort로 조회한 뒤 별도 빈 경계의 짧은 쓰기 트랜잭션으로 저장한다.
	 * 외부 조회가 실패하거나 비어 있으면 기존 캐시({@code existing})를 그대로 반환해 호출 흐름을 중단하지 않는다.
	 */
	public Optional<DrugDurCache> syncDurBestEffort(String itemSeq, DrugDurCache existing) {
		FetchOutcome<DurSafetyBundle> durOutcome = fetch(
				"dur_bundle",
				() -> Optional.ofNullable(mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq))
		);
		if (durOutcome.isPresent()) {
			return Optional.of(persistenceService.upsertDurCache(itemSeq, durOutcome.value()));
		}
		return Optional.ofNullable(existing);
	}

	/**
	 * 만료 캐시의 백그라운드 SWR 비동기 갱신을 Spring 관리 Virtual Threads Executor로 예약한다.
	 *
	 * <p>동일 {@code itemSeq}의 중복 갱신은 {@code inFlightSwrItemSeqs}로 단일 실행(single-flight) 제어하고,
	 * 전체 동시 백그라운드 호출은 {@code swrConcurrencyLimiter}의 비차단 {@code tryAcquire()}로 fail-fast 제한해
	 * 백그라운드 부하가 포그라운드 응답 지연이나 외부 API 쿼터 소진으로 번지지 않도록 차단한다.
	 */
	public void triggerBackgroundSwrRefresh(String itemSeq, boolean refreshDrugDetail, boolean refreshDur) {
		if (!refreshDrugDetail && !refreshDur) {
			return;
		}
		if (!inFlightSwrItemSeqs.add(itemSeq)) {
			incrementSwrCounter("deduplicated");
			return;
		}
		if (!swrConcurrencyLimiter.tryAcquire()) {
			inFlightSwrItemSeqs.remove(itemSeq);
			incrementSwrCounter("shed_concurrency");
			log.debug("SWR 동시성 상한 도달로 백그라운드 갱신 생략(fail-fast): itemSeq={}", itemSeq);
			return;
		}

		incrementSwrCounter("triggered");
		try {
			drugSwrExecutor.execute(() -> {
				try {
					runSwrRefreshInBackground(itemSeq, refreshDrugDetail, refreshDur);
					incrementSwrCounter("completed");
				} catch (Exception ex) {
					incrementSwrCounter("failed");
					log.debug("만료 캐시 백그라운드 SWR 갱신 실패(무시): itemSeq={}", itemSeq, ex);
				} finally {
					// 예외 발생 여부와 무관하게 퍼밋과 in-flight 키를 반드시 해제해 누수를 방지한다.
					swrConcurrencyLimiter.release();
					inFlightSwrItemSeqs.remove(itemSeq);
				}
			});
		} catch (RejectedExecutionException ex) {
			// Graceful Shutdown 등으로 제출이 거부된 경우에도 선점한 퍼밋과 in-flight 키를 즉시 복구한다.
			swrConcurrencyLimiter.release();
			inFlightSwrItemSeqs.remove(itemSeq);
			incrementSwrCounter("rejected");
			log.debug("drugSwrExecutor 종료/거부로 백그라운드 SWR 갱신 생략: itemSeq={}", itemSeq, ex);
		}
	}

	boolean isSwrInFlight(String itemSeq) {
		return itemSeq != null && inFlightSwrItemSeqs.contains(itemSeq.trim());
	}

	int availableSwrPermits() {
		return swrConcurrencyLimiter.availablePermits();
	}

	/**
	 * 의약품 로컬 캐시({@link DrugCache})가 TTL 유효 기간 내에 있는지 판별한다.
	 */
	public boolean isDrugFresh(DrugCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = resolveCacheTtlHours();
		return cache.getLastSyncedAt().isAfter(OffsetDateTime.now().minusHours(ttlHours));
	}

	/**
	 * DUR 로컬 캐시({@link DrugDurCache})가 TTL 유효 기간 내에 있는지 판별한다.
	 */
	public boolean isDurFresh(DrugDurCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = mfdsDurProperties != null && mfdsDurProperties.cacheTtlHours() > 0
				? mfdsDurProperties.cacheTtlHours()
				: DEFAULT_CACHE_TTL_HOURS;
		return cache.getLastSyncedAt().isAfter(OffsetDateTime.now().minusHours(ttlHours));
	}

	/**
	 * 백그라운드 워커에서 만료된 의약품 상세·DUR 데이터를 트랜잭션 밖에서 병렬 수집한 뒤
	 * {@link DrugCachePersistenceService#persistSwrRefreshResult}의 짧은 쓰기 트랜잭션으로 반영한다.
	 */
	private void runSwrRefreshInBackground(String itemSeq, boolean refreshDrugDetail, boolean refreshDur) {
		FetchOutcome<MfdsPermitDetailItem> permitOutcome;
		FetchOutcome<MfdsDrugItem> easyOutcome;
		FetchOutcome<DurSafetyBundle> durOutcome;

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			CompletableFuture<FetchOutcome<MfdsPermitDetailItem>> permitFuture = refreshDrugDetail
					? CompletableFuture.supplyAsync(
							() -> fetch("permit_detail", () -> mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());
			CompletableFuture<FetchOutcome<MfdsDrugItem>> easyFuture = refreshDrugDetail
					? CompletableFuture.supplyAsync(
							() -> fetch("easy_drug", () -> mfdsEasyDrugClient.findByItemSeq(itemSeq)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());
			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = refreshDur
					? CompletableFuture.supplyAsync(
							() -> fetch("dur_bundle", () -> Optional.ofNullable(
									mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq)
							)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());

			CompletableFuture.allOf(permitFuture, easyFuture, durFuture).join();
			permitOutcome = permitFuture.join();
			easyOutcome = easyFuture.join();
			durOutcome = durFuture.join();
		}

		String fallbackPermitImage = null;
		if (refreshDrugDetail && (permitOutcome.isPresent() || easyOutcome.isPresent())) {
			String existingImageUrl = persistenceService.findDrugCacheByItemSeq(itemSeq)
					.map(DrugCache::getItemImageUrl)
					.orElse(null);
			fallbackPermitImage = resolveMissingImageFromPermitList(
					itemSeq,
					permitOutcome.optionalValue().orElse(null),
					easyOutcome.optionalValue().orElse(null),
					existingImageUrl
			);
		}

		persistenceService.persistSwrRefreshResult(
				itemSeq,
				refreshDrugDetail,
				refreshDur,
				permitOutcome.optionalValue(),
				easyOutcome.optionalValue(),
				durOutcome.optionalValue(),
				fallbackPermitImage
		);
	}

	private Tier2FetchResult fetchTier2ExternalData(String itemSeq, boolean needDrugSync, boolean needDurSync) {
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			CompletableFuture<FetchOutcome<MfdsPermitListItem>> permitListFuture = needDrugSync
					? CompletableFuture.supplyAsync(
							() -> fetch("permit_list", () -> findPermitListItemByItemSeq(itemSeq)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());

			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = needDurSync
					? CompletableFuture.supplyAsync(
							() -> fetch("dur_bundle", () -> Optional.ofNullable(
									mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq)
							)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());

			CompletableFuture.allOf(permitListFuture, durFuture).join();
			FetchOutcome<MfdsPermitListItem> permitListOutcome = permitListFuture.join();
			FetchOutcome<DurSafetyBundle> durOutcome = durFuture.join();

			// 1단계 경량 허가 목록이 확보되었거나 약품 동기화가 불필요하면 상세/e약은요 폴백 없이 종료한다.
			if (!needDrugSync || permitListOutcome.isPresent()) {
				return new Tier2FetchResult(
						permitListOutcome,
						FetchOutcome.empty(),
						FetchOutcome.empty(),
						durOutcome
				);
			}

			// 허가 목록 엔드포인트에서 누락되거나 실패한 품목만 2단계 허가 상세·e약은요 병렬 조회로 폴백한다.
			CompletableFuture<FetchOutcome<MfdsPermitDetailItem>> fallbackPermitFuture =
					CompletableFuture.supplyAsync(
							() -> fetch("permit_detail", () -> mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<MfdsDrugItem>> fallbackEasyFuture =
					CompletableFuture.supplyAsync(
							() -> fetch("easy_drug", () -> mfdsEasyDrugClient.findByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture.allOf(fallbackPermitFuture, fallbackEasyFuture).join();
			return new Tier2FetchResult(
					permitListOutcome,
					fallbackPermitFuture.join(),
					fallbackEasyFuture.join(),
					durOutcome
			);
		}
	}

	private Optional<MfdsPermitListItem> findPermitListItemByItemSeq(String itemSeq) {
		MfdsPageResult<MfdsPermitListItem> pageResult = mfdsPermitClient.searchPermitList(null, itemSeq, 1, 1);
		if (pageResult == null || pageResult.items() == null || pageResult.items().isEmpty()) {
			return Optional.empty();
		}
		for (MfdsPermitListItem item : pageResult.items()) {
			if (item != null && hasText(item.itemSeq()) && itemSeq.equals(item.itemSeq().trim())) {
				return Optional.of(item);
			}
		}
		return Optional.ofNullable(pageResult.items().getFirst());
	}

	/**
	 * e약은요 응답과 기존 캐시 모두에 제품 이미지가 없을 때만 허가 목록 API에서 대표 이미지 URL을 보조 조회한다.
	 */
	private String resolveMissingImageFromPermitList(
			String itemSeq,
			MfdsPermitDetailItem permitDetail,
			MfdsDrugItem easyDrug,
			String existingImageUrl
	) {
		if (easyDrug != null && hasText(easyDrug.itemImage())) {
			return null;
		}
		if (hasText(existingImageUrl)) {
			return existingImageUrl;
		}
		if (permitDetail == null) {
			return null;
		}
		FetchOutcome<MfdsPageResult<MfdsPermitListItem>> listOutcome = fetch(
				"permit_list",
				() -> Optional.ofNullable(mfdsPermitClient.searchPermitList(null, itemSeq, 1, 1))
		);
		if (listOutcome.isPresent() && !listOutcome.value().items().isEmpty()) {
			String img = listOutcome.value().items().getFirst().bigPrdtImgUrl();
			return hasText(img) ? img.trim() : null;
		}
		return null;
	}

	private long resolveCacheTtlHours() {
		long easyTtl = mfdsEasyDrugProperties != null ? mfdsEasyDrugProperties.cacheTtlHours() : 0L;
		long permitTtl = mfdsPermitProperties != null ? mfdsPermitProperties.cacheTtlHours() : 0L;
		long ttl = permitTtl > 0 ? permitTtl : easyTtl;
		return ttl > 0 ? ttl : DEFAULT_CACHE_TTL_HOURS;
	}

	/**
	 * 단건 식약처 API 호출을 감싸 지연 메트릭을 기록하고, 외부 통신 장애나 런타임 예외를 {@link FetchOutcome#error}로
	 * 격리한다. 병렬 호출 중 한 API의 오류가 형제 Future 결과를 무효화하지 않도록 보호하며, 그 외 도메인 예외는 그대로 전파한다.
	 */
	private <T> FetchOutcome<T> fetch(String apiName, Supplier<Optional<T>> call) {
		Timer.Sample sample = startTimer();
		String outcome = "error";
		try {
			Optional<T> result = call.get();
			if (result == null || result.isEmpty()) {
				outcome = "empty";
				return FetchOutcome.empty();
			}
			outcome = "success";
			return FetchOutcome.present(result.get());
		} catch (BusinessException ex) {
			if (ex.getErrorCode() == ErrorCode.DRUG_EXTERNAL_API_ERROR) {
				return FetchOutcome.error(ex);
			}
			throw ex;
		} catch (RuntimeException ex) {
			return FetchOutcome.error(ex);
		} finally {
			stopTimer(sample, apiName, outcome);
		}
	}

	private Timer.Sample startTimer() {
		return meterRegistry != null ? Timer.start(meterRegistry) : null;
	}

	private void stopTimer(Timer.Sample sample, String apiName, String outcome) {
		if (sample == null || meterRegistry == null) {
			return;
		}
		sample.stop(
				Timer.builder(METRIC_MFDS_API_DURATION)
						.description("MFDS OpenAPI call latency")
						.tag("api", apiName)
						.tag("outcome", outcome)
						.register(meterRegistry)
		);
	}

	private void incrementSwrCounter(String result) {
		if (meterRegistry == null) {
			return;
		}
		meterRegistry.counter(METRIC_SWR_REQUESTS, "result", result).increment();
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
