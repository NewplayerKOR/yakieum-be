package com.phillog.domain.drug.service;

import com.phillog.domain.drug.client.MfdsDurClient;
import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsDurProperties;
import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsEasyDrugProperties;
import com.phillog.domain.drug.client.MfdsPermitClient;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.phillog.domain.drug.client.MfdsPermitProperties;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.domain.drug.config.DrugSwrProperties;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.service.DrugSyncModels.FetchOutcome;
import com.phillog.domain.drug.service.DrugSyncModels.Tier2FetchResult;
import com.phillog.domain.drug.service.DrugSyncModels.Tier3FetchResult;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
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
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 식약처 OpenAPI(허가정보·e약은요·DUR) Tier 1~3 외부 병렬 동기화 및 SWR 백그라운드 갱신 오케스트레이터.
 * DB 트랜잭션을 열지 않고 외부 HTTP I/O만 수행하며, 영속화는 DrugCachePersistenceService의 짧은 트랜잭션에 위임한다.
 */
@Slf4j
@Service
public class DrugSyncOrchestrator {

	private static final long DEFAULT_CACHE_TTL_HOURS = 168L;

	private final MfdsEasyDrugClient mfdsEasyDrugClient;
	private final MfdsPermitClient mfdsPermitClient;
	private final MfdsDurClient mfdsDurClient;
	private final MfdsEasyDrugProperties mfdsEasyDrugProperties;
	private final MfdsPermitProperties mfdsPermitProperties;
	private final MfdsDurProperties mfdsDurProperties;
	private final DrugCachePersistenceService persistenceService;
	private final ExecutorService drugSwrExecutor;
	private final Semaphore swrConcurrencyLimiter;
	private final Set<String> inFlightSwrItemSeqs = ConcurrentHashMap.newKeySet();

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
	}

	/**
	 * Tier 1 식약처 제품 허가 목록을 검색한다 (트랜잭션 외부 HTTP I/O).
	 */
	public MfdsPageResult<MfdsPermitListItem> searchPermitList(String keyword, int pageNo, int numOfRows) {
		return mfdsPermitClient.searchPermitList(keyword, null, pageNo, numOfRows);
	}

	/**
	 * Tier 3 의약품 상세 외부 병렬 동기화(허가 상세 + e약은요 + 미캐시 시 DUR 8종 + 누락 이미지 보완)를 트랜잭션 밖에서 수행한다.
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
							() -> fetch(() -> mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<MfdsDrugItem>> easyFuture =
					CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsEasyDrugClient.findByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = durPresent
					? CompletableFuture.completedFuture(FetchOutcome.empty())
					: CompletableFuture.supplyAsync(
							() -> fetch(() -> Optional.ofNullable(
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
	 * Tier 2 다건 후보 품목의 외부 병렬 조회(경량 허가 목록 + DUR 8종, 미발견 시 상세/e약은요 폴백)를 트랜잭션 밖에서 수행한다.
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
	 * 단건 DUR 안전성 번들을 트랜잭션 밖에서 best-effort로 조회한 뒤 짧은 트랜잭션으로 저장한다.
	 */
	public Optional<DrugDurCache> syncDurBestEffort(String itemSeq, DrugDurCache existing) {
		FetchOutcome<DurSafetyBundle> durOutcome = fetch(
				() -> Optional.ofNullable(mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq))
		);
		if (durOutcome.isPresent()) {
			return Optional.of(persistenceService.upsertDurCache(itemSeq, durOutcome.value()));
		}
		return Optional.ofNullable(existing);
	}

	/**
	 * 만료 캐시의 백그라운드 SWR 비동기 갱신을 Spring 관리 ExecutorService와 Semaphore 동시성 상한 내에서 실행한다.
	 */
	public void triggerBackgroundSwrRefresh(String itemSeq, boolean refreshDrugDetail, boolean refreshDur) {
		if (!refreshDrugDetail && !refreshDur) {
			return;
		}
		if (!inFlightSwrItemSeqs.add(itemSeq)) {
			return;
		}
		if (!swrConcurrencyLimiter.tryAcquire()) {
			inFlightSwrItemSeqs.remove(itemSeq);
			log.debug("SWR 동시성 상한 도달로 백그라운드 갱신 생략(fail-fast): itemSeq={}", itemSeq);
			return;
		}

		try {
			drugSwrExecutor.execute(() -> {
				try {
					runSwrRefreshInBackground(itemSeq, refreshDrugDetail, refreshDur);
				} catch (Exception ex) {
					log.debug("만료 캐시 백그라운드 SWR 갱신 실패(무시): itemSeq={}", itemSeq, ex);
				} finally {
					swrConcurrencyLimiter.release();
					inFlightSwrItemSeqs.remove(itemSeq);
				}
			});
		} catch (RejectedExecutionException ex) {
			swrConcurrencyLimiter.release();
			inFlightSwrItemSeqs.remove(itemSeq);
			log.debug("drugSwrExecutor 종료/거부로 백그라운드 SWR 갱신 생략: itemSeq={}", itemSeq, ex);
		}
	}

	boolean isSwrInFlight(String itemSeq) {
		return itemSeq != null && inFlightSwrItemSeqs.contains(itemSeq.trim());
	}

	int availableSwrPermits() {
		return swrConcurrencyLimiter.availablePermits();
	}

	public boolean isDrugFresh(DrugCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = resolveCacheTtlHours();
		return cache.getLastSyncedAt().isAfter(OffsetDateTime.now().minusHours(ttlHours));
	}

	public boolean isDurFresh(DrugDurCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = mfdsDurProperties != null && mfdsDurProperties.cacheTtlHours() > 0
				? mfdsDurProperties.cacheTtlHours()
				: DEFAULT_CACHE_TTL_HOURS;
		return cache.getLastSyncedAt().isAfter(OffsetDateTime.now().minusHours(ttlHours));
	}

	private void runSwrRefreshInBackground(String itemSeq, boolean refreshDrugDetail, boolean refreshDur) {
		FetchOutcome<MfdsPermitDetailItem> permitOutcome;
		FetchOutcome<MfdsDrugItem> easyOutcome;
		FetchOutcome<DurSafetyBundle> durOutcome;

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			CompletableFuture<FetchOutcome<MfdsPermitDetailItem>> permitFuture = refreshDrugDetail
					? CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());
			CompletableFuture<FetchOutcome<MfdsDrugItem>> easyFuture = refreshDrugDetail
					? CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsEasyDrugClient.findByItemSeq(itemSeq)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());
			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = refreshDur
					? CompletableFuture.supplyAsync(
							() -> fetch(() -> Optional.ofNullable(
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
							() -> fetch(() -> findPermitListItemByItemSeq(itemSeq)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());

			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = needDurSync
					? CompletableFuture.supplyAsync(
							() -> fetch(() -> Optional.ofNullable(
									mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq)
							)),
							executor
					)
					: CompletableFuture.completedFuture(FetchOutcome.empty());

			CompletableFuture.allOf(permitListFuture, durFuture).join();
			FetchOutcome<MfdsPermitListItem> permitListOutcome = permitListFuture.join();
			FetchOutcome<DurSafetyBundle> durOutcome = durFuture.join();

			if (!needDrugSync || permitListOutcome.isPresent()) {
				return new Tier2FetchResult(
						permitListOutcome,
						FetchOutcome.empty(),
						FetchOutcome.empty(),
						durOutcome
				);
			}

			CompletableFuture<FetchOutcome<MfdsPermitDetailItem>> fallbackPermitFuture =
					CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<MfdsDrugItem>> fallbackEasyFuture =
					CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsEasyDrugClient.findByItemSeq(itemSeq)),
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

	private static <T> FetchOutcome<T> fetch(Supplier<Optional<T>> call) {
		try {
			Optional<T> result = call.get();
			if (result == null || result.isEmpty()) {
				return FetchOutcome.empty();
			}
			return FetchOutcome.present(result.get());
		} catch (BusinessException ex) {
			if (ex.getErrorCode() == ErrorCode.DRUG_EXTERNAL_API_ERROR) {
				return FetchOutcome.error(ex);
			}
			throw ex;
		} catch (RuntimeException ex) {
			return FetchOutcome.error(ex);
		}
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
