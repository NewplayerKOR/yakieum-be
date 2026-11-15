package com.phillog.domain.drug.service;

import com.phillog.domain.drug.client.MfdsDurClient;
import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.phillog.domain.drug.client.MfdsDurProperties;
import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsEasyDrugProperties;
import com.phillog.domain.drug.client.MfdsPermitClient;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.phillog.domain.drug.client.MfdsPermitProperties;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.domain.drug.client.MfdsXmlDocParser;
import com.phillog.domain.drug.client.MfdsXmlDocParser.NbDocSections;
import com.phillog.domain.drug.dto.DrugDetailResponse;
import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.entity.DurContraindicatedTarget;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.drug.repository.DrugDurCacheRepository;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 식약처 제품 허가정보(DrugPrdtPrmsnInfoService08) · e약은요(DrbEasyDrugInfoService) ·
 * DUR(DURPrdlstInfoService03) 하이브리드 의약품 검색, 병렬 동기화 및 안전성 평가 서비스.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DrugService {

	private static final int MIN_KEYWORD_LENGTH = 2;
	private static final int DEFAULT_PAGE_SIZE = 10;
	private static final int MAX_PAGE_SIZE = 50;
	private static final long DEFAULT_CACHE_TTL_HOURS = 168L;
	private static final long SEARCH_CACHE_TTL_HOURS = 6L;
	private static final String SEARCH_CACHE_KEY_PREFIX = "drug:search:";
	private static final String FILTER_ALL = "ALL";
	private static final String FILTER_ETC = "ETC";
	private static final String FILTER_OTC = "OTC";

	private final DrugCacheRepository drugCacheRepository;
	private final DrugDurCacheRepository drugDurCacheRepository;
	private final MedicationRepository medicationRepository;
	private final MfdsEasyDrugClient mfdsEasyDrugClient;
	private final MfdsPermitClient mfdsPermitClient;
	private final MfdsDurClient mfdsDurClient;
	private final MfdsEasyDrugProperties mfdsEasyDrugProperties;
	private final MfdsPermitProperties mfdsPermitProperties;
	private final MfdsDurProperties mfdsDurProperties;
	private final StringRedisTemplate stringRedisTemplate;
	private final DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;
	private final ProfileAccessValidator profileAccessValidator;
	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final Set<String> inFlightSwrItemSeqs = ConcurrentHashMap.newKeySet();

	/**
	 * 기본 검색 필터(ALL, 허가취소 제외)로 의약품을 통합 검색한다.
	 */
	@Transactional
	public PageResponse<DrugSearchItemResponse> searchDrugs(String keyword, int page, int size) {
		return searchDrugs(keyword, FILTER_ALL, false, page, size);
	}

	/**
	 * 제품명 키워드로 식약처 제품 허가 목록(getDrugPrdtPrmsnInq08)을 검색하고,
	 * Redis 검색 캐시(TTL 6h) 및 로컬 e약은요 요약/이미지를 결합해 반환한다 (GET /api/v1/drugs/search).
	 */
	@Transactional
	public PageResponse<DrugSearchItemResponse> searchDrugs(
			String keyword,
			String etcOtc,
			boolean includeCanceled,
			int page,
			int size
	) {
		if (keyword == null || keyword.trim().length() < MIN_KEYWORD_LENGTH) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"의약품 검색어는 최소 2자 이상이어야 합니다."
			);
		}

		String normalizedKeyword = keyword.trim();
		String normalizedEtcOtc = normalizeEtcOtcFilter(etcOtc);
		int safePage = Math.max(page, 0);
		int safeSize = (size <= 0 || size > MAX_PAGE_SIZE) ? DEFAULT_PAGE_SIZE : size;
		Pageable pageable = PageRequest.of(safePage, safeSize);

		String cacheKey = buildSearchCacheKey(
				normalizedKeyword,
				normalizedEtcOtc,
				includeCanceled,
				safePage,
				safeSize
		);
		Optional<PageResponse<DrugSearchItemResponse>> cachedSearch = readSearchCache(cacheKey);
		if (cachedSearch.isPresent()) {
			return cachedSearch.get();
		}

		try {
			MfdsPageResult<MfdsPermitListItem> permitResult = mfdsPermitClient.searchPermitList(
					normalizedKeyword,
					null,
					safePage + 1,
					safeSize
			);

			if (permitResult == null || permitResult.items().isEmpty()) {
				PageResponse<DrugSearchItemResponse> emptyPage = PageResponse.from(Page.empty(pageable));
				writeSearchCache(cacheKey, emptyPage);
				return emptyPage;
			}

			List<MfdsPermitListItem> filteredItems = permitResult.items().stream()
					.filter(item -> hasText(item.itemSeq()))
					.filter(item -> includeCanceled || !item.isCanceled())
					.filter(item -> matchesEtcOtc(item.spcltyPblc(), normalizedEtcOtc))
					.toList();

			List<String> itemSeqs = filteredItems.stream()
					.map(item -> item.itemSeq().trim())
					.distinct()
					.toList();

			Map<String, DrugCache> localCacheByItemSeq = itemSeqs.isEmpty()
					? new LinkedHashMap<>()
					: drugCacheRepository.findByItemSeqIn(itemSeqs).stream()
							.collect(Collectors.toMap(
									DrugCache::getItemSeq,
									Function.identity(),
									(first, ignored) -> first,
									LinkedHashMap::new
							));

			List<DrugSearchItemResponse> content = new ArrayList<>(filteredItems.size());
			for (MfdsPermitListItem item : filteredItems) {
				String itemSeq = item.itemSeq().trim();
				DrugCache local = localCacheByItemSeq.get(itemSeq);
				DrugCache upserted = upsertLightweightPermitItem(itemSeq, item, local);
				localCacheByItemSeq.put(itemSeq, upserted);
				content.add(toSearchItemResponse(item, upserted));
			}

			int droppedCount = permitResult.items().size() - content.size();
			long totalElements = adjustFilteredTotalElements(
					safePage,
					safeSize,
					permitResult.totalCount(),
					permitResult.items().size(),
					content.size(),
					droppedCount
			);

			PageResponse<DrugSearchItemResponse> resultPage = PageResponse.from(
					new PageImpl<>(content, pageable, totalElements)
			);
			writeSearchCache(cacheKey, resultPage);
			return resultPage;
		} catch (BusinessException ex) {
			if (ex.getErrorCode() == ErrorCode.DRUG_EXTERNAL_API_ERROR) {
				Page<DrugCache> fallbackPage = drugCacheRepository
						.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(normalizedKeyword, pageable);
				if (!fallbackPage.isEmpty()) {
					List<DrugSearchItemResponse> filteredFallback = fallbackPage.getContent().stream()
							.filter(cache -> includeCanceled || !isCanceledStatus(cache.getCancelName()))
							.filter(cache -> matchesEtcOtc(cache.getEtcOtcName(), normalizedEtcOtc))
							.map(DrugSearchItemResponse::from)
							.toList();
					if (!filteredFallback.isEmpty()) {
						return PageResponse.from(
								new PageImpl<>(filteredFallback, pageable, fallbackPage.getTotalElements())
						);
					}
				}
			}
			throw ex;
		}
	}

	/**
	 * 품목기준코드(itemSeq)로 의약품 상세 정보(허가정보+e약은요+DUR 요약) 및 프로필 맞춤형 주의 배지를 조회한다.
	 */
	@Transactional
	public DrugDetailResponse getDrugDetail(Long userId, String itemSeq, Long profileId) {
		if (itemSeq == null || itemSeq.isBlank()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT);
		}

		Profile targetProfile = null;
		if (profileId != null) {
			targetProfile = profileAccessValidator.validateViewerOrAbove(profileId, userId).profile();
		}

		String normalizedItemSeq = itemSeq.trim();
		DrugCache drugCache = getOrSyncDrugCacheByItemSeq(normalizedItemSeq);
		DrugDurCache durCache = drugDurCacheRepository.findByItemSeq(normalizedItemSeq).orElse(null);

		List<Medication> activeMedications = List.of();
		Map<String, DrugDurCache> peerDurCaches = Map.of();
		if (targetProfile != null) {
			activeMedications = medicationRepository.findAllWithDrugCacheByProfileIdAndActive(
					targetProfile.getId(),
					true
			);
			if (activeMedications != null && !activeMedications.isEmpty()) {
				peerDurCaches = findDurCacheMapByMedications(activeMedications);
			}
		}

		List<DrugWarningResponse> warnings = evaluateWarnings(
				drugCache,
				durCache,
				targetProfile,
				activeMedications,
				peerDurCaches
		);
		return DrugDetailResponse.of(drugCache, durCache, warnings);
	}

	/**
	 * Tier 3 의약품 상세 동기화 (GET /api/v1/drugs/{itemSeq}):
	 * 로컬 DrugCache가 미존재하거나 Tier 1/2 경량 요약 상태(isLightweightSummary == true)일 때만
	 * 허가상세(DtlInq08) + e약은요 + (DUR 미캐시 시 DUR 8종)를 Virtual Threads로 병렬 동기화해 상세 본문을 채우며,
	 * 이미 상세 완결된 캐시가 TTL 만료된 경우에는 기존 캐시를 즉시 반환하고 백그라운드 Virtual Thread에서 비동기 갱신(SWR)한다.
	 */
	@Transactional
	public DrugCache getOrSyncDrugCacheByItemSeq(String itemSeq) {
		String normalizedItemSeq = itemSeq.trim();
		Optional<DrugCache> cachedDrugOpt = drugCacheRepository.findByItemSeq(normalizedItemSeq);
		Optional<DrugDurCache> cachedDurOpt = drugDurCacheRepository.findByItemSeq(normalizedItemSeq);

		boolean detailComplete = cachedDrugOpt.isPresent() && !cachedDrugOpt.get().isLightweightSummary();
		boolean drugFresh = cachedDrugOpt.isPresent() && isDrugFresh(cachedDrugOpt.get());
		boolean durPresent = cachedDurOpt.isPresent();
		boolean durFresh = durPresent && isDurFresh(cachedDurOpt.get());

		if (detailComplete) {
			if (drugFresh && durFresh) {
				return cachedDrugOpt.get();
			}
			// 기존 테스트/시드처럼 상세 완결 약품 캐시가 Fresh이고 DUR 동기화만 누락된 경우, 약품 API 재호출 없이 DUR만 best-effort 보강
			if (drugFresh && !durPresent) {
				syncDurBestEffort(normalizedItemSeq, null);
				return cachedDrugOpt.get();
			}
			// SWR (Stale-While-Revalidate): 상세 완결 캐시가 이미 존재하나 TTL이 만료된 경우 기존 캐시 즉시 반환 + 백그라운드 비동기 갱신
			if (!durPresent) {
				syncDurBestEffort(normalizedItemSeq, null);
				triggerBackgroundSwrRefresh(normalizedItemSeq, !drugFresh, false);
			} else {
				triggerBackgroundSwrRefresh(normalizedItemSeq, !drugFresh, !durFresh);
			}
			return cachedDrugOpt.get();
		}

		if (durPresent && !durFresh) {
			triggerBackgroundSwrRefresh(normalizedItemSeq, false, true);
		}

		FetchOutcome<MfdsPermitDetailItem> permitOutcome;
		FetchOutcome<MfdsDrugItem> easyOutcome;
		FetchOutcome<DurSafetyBundle> durOutcome;

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			CompletableFuture<FetchOutcome<MfdsPermitDetailItem>> permitFuture =
					CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsPermitClient.findPermitDetailByItemSeq(normalizedItemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<MfdsDrugItem>> easyFuture =
					CompletableFuture.supplyAsync(
							() -> fetch(() -> mfdsEasyDrugClient.findByItemSeq(normalizedItemSeq)),
							executor
					);
			CompletableFuture<FetchOutcome<DurSafetyBundle>> durFuture = durPresent
					? CompletableFuture.completedFuture(FetchOutcome.empty())
					: CompletableFuture.supplyAsync(
							() -> fetch(() -> Optional.ofNullable(
									mfdsDurClient.fetchSafetyBundleByItemSeq(normalizedItemSeq)
							)),
							executor
					);

			CompletableFuture.allOf(permitFuture, easyFuture, durFuture).join();
			permitOutcome = permitFuture.join();
			easyOutcome = easyFuture.join();
			durOutcome = durFuture.join();
		}

		Optional<MfdsPermitDetailItem> permitOpt = permitOutcome.optionalValue();
		Optional<MfdsDrugItem> easyOpt = easyOutcome.optionalValue();

		if (permitOpt.isEmpty() && easyOpt.isEmpty() && cachedDrugOpt.isEmpty()) {
			if (permitOutcome.isError() || easyOutcome.isError()) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}
			throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
		}

		if (durOutcome.isPresent()) {
			upsertDurCache(normalizedItemSeq, durOutcome.value(), cachedDurOpt.orElse(null));
		}

		if (permitOpt.isEmpty() && easyOpt.isEmpty()) {
			return cachedDrugOpt.get();
		}

		String fallbackPermitImage = resolveMissingImageFromPermitList(
				normalizedItemSeq,
				permitOpt.orElse(null),
				easyOpt.orElse(null),
				cachedDrugOpt.orElse(null)
		);

		return upsertHybridDrugCache(
				normalizedItemSeq,
				cachedDrugOpt.orElse(null),
				permitOpt.orElse(null),
				easyOpt.orElse(null),
				fallbackPermitImage
		);
	}

	/**
	 * Tier 2 경량 단건 동기화 (복용 약물 등록 및 단건 DUR 점검용):
	 * 대용량 허가 상세 XML(getDrugPrdtPrmsnDtlInq08) 및 e약은요를 호출하지 않고,
	 * 품목 기본정보(로컬 캐시 또는 경량 허가목록)와 DrugDurCache(DUR 8종 병렬)만 선택 동기화한다.
	 */
	@Transactional
	public DrugCache getOrSyncLightweightDrugByItemSeq(String itemSeq) {
		if (!hasText(itemSeq)) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT);
		}
		String normalized = itemSeq.trim();
		Map<String, DrugCache> synced = getOrSyncLightweightDrugsByItemSeqs(List.of(normalized));
		DrugCache drugCache = synced.get(normalized);
		if (drugCache == null) {
			throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
		}
		return drugCache;
	}

	/**
	 * Tier 2 다건 후보 일괄 경량·병렬 동기화 (POST .../medications/dur-check):
	 * 후보 itemSeqs를 로컬 캐시에서 배치 조회(findByItemSeqIn)한 뒤,
	 * 미캐시 품목들만 Virtual Threads로 일괄 병렬 동기화(경량 허가목록 + DUR 8종)하여 요청 순서대로 반환한다.
	 */
	@Transactional
	public Map<String, DrugCache> getOrSyncLightweightDrugsByItemSeqs(Collection<String> itemSeqs) {
		if (itemSeqs == null || itemSeqs.isEmpty()) {
			return Map.of();
		}
		List<String> normalizedSeqs = itemSeqs.stream()
				.filter(DrugService::hasText)
				.map(String::trim)
				.distinct()
				.toList();
		if (normalizedSeqs.isEmpty()) {
			return Map.of();
		}

		List<DrugCache> cachedDrugs = drugCacheRepository.findByItemSeqIn(normalizedSeqs);
		Map<String, DrugCache> existingDrugMap = new LinkedHashMap<>();
		if (cachedDrugs != null) {
			for (DrugCache drug : cachedDrugs) {
				if (drug != null && hasText(drug.getItemSeq())) {
					existingDrugMap.putIfAbsent(drug.getItemSeq().trim(), drug);
				}
			}
		}

		List<DrugDurCache> cachedDurs = drugDurCacheRepository.findByItemSeqIn(normalizedSeqs);
		Map<String, DrugDurCache> existingDurMap = new LinkedHashMap<>();
		if (cachedDurs != null) {
			for (DrugDurCache dur : cachedDurs) {
				if (dur != null && hasText(dur.getItemSeq())) {
					existingDurMap.putIfAbsent(dur.getItemSeq().trim(), dur);
				}
			}
		}

		List<String> seqsNeedingSync = new ArrayList<>();
		for (String seq : normalizedSeqs) {
			DrugCache existingDrug = existingDrugMap.get(seq);
			DrugDurCache existingDur = existingDurMap.get(seq);

			boolean drugExpiredDetail = existingDrug != null
					&& !existingDrug.isLightweightSummary()
					&& !isDrugFresh(existingDrug);
			boolean durExpired = existingDur != null && !isDurFresh(existingDur);
			if (drugExpiredDetail || durExpired) {
				triggerBackgroundSwrRefresh(seq, drugExpiredDetail, durExpired);
			}

			if (existingDrug == null || existingDur == null) {
				seqsNeedingSync.add(seq);
			}
		}

		Map<String, Tier2FetchResult> fetchedBySeq = new LinkedHashMap<>();
		if (!seqsNeedingSync.isEmpty()) {
			try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
				Map<String, CompletableFuture<Tier2FetchResult>> futures = new LinkedHashMap<>(seqsNeedingSync.size());
				for (String seq : seqsNeedingSync) {
					boolean needDrugSync = !existingDrugMap.containsKey(seq);
					boolean needDurSync = !existingDurMap.containsKey(seq);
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
		}

		Map<String, DrugCache> resultMap = new LinkedHashMap<>(normalizedSeqs.size());
		for (String seq : normalizedSeqs) {
			DrugCache existingDrug = existingDrugMap.get(seq);
			DrugDurCache existingDur = existingDurMap.get(seq);
			Tier2FetchResult fetched = fetchedBySeq.get(seq);

			if (existingDrug != null) {
				if (existingDur == null && fetched != null && fetched.durOutcome().isPresent()) {
					upsertDurCache(seq, fetched.durOutcome().value(), null);
				}
				resultMap.put(seq, existingDrug);
				continue;
			}

			if (fetched == null) {
				throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
			}

			if (fetched.permitListOutcome().isPresent()) {
				if (fetched.durOutcome().isPresent()) {
					upsertDurCache(seq, fetched.durOutcome().value(), existingDur);
				}
				DrugCache savedSummary = upsertLightweightPermitItem(
						seq,
						fetched.permitListOutcome().value(),
						null
				);
				resultMap.put(seq, savedSummary);
				continue;
			}

			Optional<MfdsPermitDetailItem> fallbackPermitOpt = fetched.fallbackPermitDetailOutcome().optionalValue();
			Optional<MfdsDrugItem> fallbackEasyOpt = fetched.fallbackEasyOutcome().optionalValue();
			if (fallbackPermitOpt.isEmpty() && fallbackEasyOpt.isEmpty()) {
				if (fetched.permitListOutcome().isError()
						|| fetched.fallbackPermitDetailOutcome().isError()
						|| fetched.fallbackEasyOutcome().isError()) {
					throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
				}
				throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
			}

			if (fetched.durOutcome().isPresent()) {
				upsertDurCache(seq, fetched.durOutcome().value(), existingDur);
			}
			DrugCache savedFallback = upsertHybridDrugCache(
					seq,
					null,
					fallbackPermitOpt.orElse(null),
					fallbackEasyOpt.orElse(null),
					null
			);
			resultMap.put(seq, savedFallback);
		}
		return resultMap;
	}

	/**
	 * 품목기준코드 단건 DUR 캐시를 조회하거나 만료 시 SWR 비동기 갱신(또는 미캐시 시 동기화)한다 (best-effort 폴백 포함).
	 */
	@Transactional
	public Optional<DrugDurCache> getOrSyncDurCacheByItemSeq(String itemSeq) {
		if (!hasText(itemSeq)) {
			return Optional.empty();
		}
		String normalized = itemSeq.trim();
		Optional<DrugDurCache> cachedOpt = drugDurCacheRepository.findByItemSeq(normalized);
		if (cachedOpt.isPresent()) {
			if (isDurFresh(cachedOpt.get())) {
				return cachedOpt;
			}
			triggerBackgroundSwrRefresh(normalized, false, true);
			return cachedOpt;
		}
		return syncDurBestEffort(normalized, null);
	}

	private Optional<DrugDurCache> syncDurBestEffort(String itemSeq, DrugDurCache existing) {
		FetchOutcome<DurSafetyBundle> durOutcome = fetch(
				() -> Optional.ofNullable(mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq))
		);
		if (durOutcome.isPresent()) {
			return Optional.of(upsertDurCache(itemSeq, durOutcome.value(), existing));
		}
		return Optional.ofNullable(existing);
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

			// 허가 목록에서 미발견된 경우에만 허가 상세 / e약은요 폴백 조회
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

	private DrugCache upsertLightweightPermitItem(
			String itemSeq,
			MfdsPermitListItem permitItem,
			DrugCache existing
	) {
		String itemName = firstNonBlank(
				cleanNullable(permitItem.itemName()),
				existing != null ? existing.getItemName() : null,
				itemSeq
		);
		String entpName = cleanNullable(permitItem.entpName());
		String etcOtcName = cleanNullable(permitItem.spcltyPblc());
		String mainIngredient = cleanNullable(permitItem.itemIngrName());
		String cancelName = cleanNullable(permitItem.cancelName());
		String itemImageUrl = cleanNullable(permitItem.bigPrdtImgUrl());

		if (existing != null) {
			existing.updateLightweightSummary(
					itemName,
					entpName,
					etcOtcName,
					mainIngredient,
					cancelName,
					itemImageUrl
			);
			DrugCache saved = drugCacheRepository.save(existing);
			return saved != null ? saved : existing;
		}

		DrugCache created = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName(itemName)
				.entpName(entpName)
				.etcOtcName(etcOtcName)
				.mainIngredient(mainIngredient)
				.cancelName(cancelName)
				.dataSource(DrugDataSource.PERMIT_INFO)
				.itemImageUrl(itemImageUrl)
				.lastSyncedAt(OffsetDateTime.now())
				.permitSyncedAt(null)
				.build();
		DrugCache saved = drugCacheRepository.save(created);
		return saved != null ? saved : created;
	}

	boolean isSwrInFlight(String itemSeq) {
		return itemSeq != null && inFlightSwrItemSeqs.contains(itemSeq.trim());
	}

	private void triggerBackgroundSwrRefresh(String itemSeq, boolean refreshDrugDetail, boolean refreshDur) {
		if (!refreshDrugDetail && !refreshDur) {
			return;
		}
		if (!inFlightSwrItemSeqs.add(itemSeq)) {
			return;
		}
		Thread.ofVirtual()
				.name("drug-swr-" + itemSeq)
				.start(() -> {
					try {
						runSwrRefreshInBackground(itemSeq, refreshDrugDetail, refreshDur);
					} catch (Exception ex) {
						log.debug("만료 캐시 백그라운드 SWR 갱신 실패(무시): itemSeq={}", itemSeq, ex);
					} finally {
						inFlightSwrItemSeqs.remove(itemSeq);
					}
				});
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

		if (refreshDur && durOutcome.isPresent()) {
			DrugDurCache existingDur = drugDurCacheRepository.findByItemSeq(itemSeq).orElse(null);
			upsertDurCache(itemSeq, durOutcome.value(), existingDur);
		}

		if (refreshDrugDetail && (permitOutcome.isPresent() || easyOutcome.isPresent())) {
			DrugCache existingDrug = drugCacheRepository.findByItemSeq(itemSeq).orElse(null);
			String fallbackPermitImage = resolveMissingImageFromPermitList(
					itemSeq,
					permitOutcome.optionalValue().orElse(null),
					easyOutcome.optionalValue().orElse(null),
					existingDrug
			);
			upsertHybridDrugCache(
					itemSeq,
					existingDrug,
					permitOutcome.optionalValue().orElse(null),
					easyOutcome.optionalValue().orElse(null),
					fallbackPermitImage
			);
		}
	}

	private String resolveMissingImageFromPermitList(
			String itemSeq,
			MfdsPermitDetailItem permitDetail,
			MfdsDrugItem easyDrug,
			DrugCache existing
	) {
		if (easyDrug != null && hasText(easyDrug.itemImage())) {
			return null;
		}
		if (existing != null && hasText(existing.getItemImageUrl())) {
			return existing.getItemImageUrl();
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

	private DrugCache upsertHybridDrugCache(
			String itemSeq,
			DrugCache existing,
			MfdsPermitDetailItem permitDetail,
			MfdsDrugItem easyDrug,
			String fallbackPermitImage
	) {
		NbDocSections nbSections = permitDetail != null
				? MfdsXmlDocParser.extractNbSections(permitDetail.nbDocData())
				: NbDocSections.empty();

		String permitEfcy = permitDetail != null ? MfdsXmlDocParser.extractPlainText(permitDetail.eeDocData()) : null;
		String permitUseMethod = permitDetail != null
				? MfdsXmlDocParser.extractPlainText(permitDetail.udDocData()) : null;
		String permitPnText = permitDetail != null
				? MfdsXmlDocParser.extractPlainText(permitDetail.pnDocData()) : null;
		String permitDeposit = permitDetail != null ? cleanNullable(permitDetail.storageMethod()) : null;

		String easyItemName = easyDrug != null ? cleanNullable(easyDrug.itemName()) : null;
		String permitItemName = permitDetail != null ? cleanNullable(permitDetail.itemName()) : null;
		String itemName = firstNonBlank(easyItemName, permitItemName, existing != null ? existing.getItemName() : null, itemSeq);

		String entpName = firstNonBlank(
				easyDrug != null ? cleanNullable(easyDrug.entpName()) : null,
				permitDetail != null ? cleanNullable(permitDetail.entpName()) : null,
				existing != null ? existing.getEntpName() : null,
				null
		);

		String etcOtcName = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.etcOtcCode()) : null,
				existing != null ? existing.getEtcOtcName() : null,
				null
		);
		String chart = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.chart()) : null,
				existing != null ? existing.getChart() : null,
				null
		);
		String mainIngredient = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.mainItemIngr()) : null,
				existing != null ? existing.getMainIngredient() : null,
				null
		);
		String cancelName = firstNonBlank(
				permitDetail != null ? cleanNullable(permitDetail.cancelName()) : null,
				existing != null ? existing.getCancelName() : null,
				null
		);

		String efcy = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.efcyQesitm()) : null,
				permitEfcy,
				existing != null ? existing.getEfcyQesitm() : null,
				null
		);
		String useMethod = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.useMethodQesitm()) : null,
				permitUseMethod,
				existing != null ? existing.getUseMethodQesitm() : null,
				null
		);
		String atpnWarn = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.atpnWarnQesitm()) : null,
				nbSections.warningText(),
				existing != null ? existing.getAtpnWarnQesitm() : null,
				null
		);
		String atpn = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.atpnQesitm()) : null,
				nbSections.fullCautionText(),
				existing != null ? existing.getAtpnQesitm() : null,
				null
		);
		String intrc = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.intrcQesitm()) : null,
				nbSections.interactionText(),
				existing != null ? existing.getIntrcQesitm() : null,
				null
		);
		String se = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.seQesitm()) : null,
				nbSections.sideEffectText(),
				existing != null ? existing.getSeQesitm() : null,
				null
		);
		String depositMethod = firstNonBlank(
				easyDrug != null ? MfdsEasyDrugClient.cleanHtmlText(easyDrug.depositMethodQesitm()) : null,
				permitDeposit,
				existing != null ? existing.getDepositMethodQesitm() : null,
				null
		);
		String pnDocText = firstNonBlank(
				permitPnText,
				existing != null ? existing.getPnDocText() : null,
				null
		);
		String itemImageUrl = firstNonBlank(
				easyDrug != null ? cleanNullable(easyDrug.itemImage()) : null,
				fallbackPermitImage,
				existing != null ? existing.getItemImageUrl() : null,
				null
		);

		DrugDataSource dataSource = resolveDataSource(
				permitDetail != null || (existing != null && existing.getPermitRawPayload() != null),
				easyDrug != null || (existing != null && existing.getRawPayload() != null)
		);

		Map<String, Object> easyRaw = easyDrug != null ? easyDrug.toRawPayloadMap() : null;
		Map<String, Object> permitRaw = permitDetail != null ? permitDetail.toRawPayloadMap() : null;
		OffsetDateTime permitSyncedAt = permitDetail != null ? OffsetDateTime.now() : null;

		if (existing != null) {
			existing.updateHybridSyncedData(
					itemName,
					entpName,
					etcOtcName,
					chart,
					mainIngredient,
					cancelName,
					dataSource,
					efcy,
					useMethod,
					atpnWarn,
					atpn,
					intrc,
					se,
					depositMethod,
					pnDocText,
					itemImageUrl,
					easyRaw,
					permitRaw,
					permitSyncedAt
			);
			DrugCache saved = drugCacheRepository.save(existing);
			return saved != null ? saved : existing;
		}

		DrugCache created = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName(itemName)
				.entpName(entpName)
				.etcOtcName(etcOtcName)
				.chart(chart)
				.mainIngredient(mainIngredient)
				.cancelName(cancelName)
				.dataSource(dataSource)
				.efcyQesitm(efcy)
				.useMethodQesitm(useMethod)
				.atpnWarnQesitm(atpnWarn)
				.atpnQesitm(atpn)
				.intrcQesitm(intrc)
				.seQesitm(se)
				.depositMethodQesitm(depositMethod)
				.pnDocText(pnDocText)
				.itemImageUrl(itemImageUrl)
				.rawPayload(easyRaw)
				.permitRawPayload(permitRaw)
				.lastSyncedAt(OffsetDateTime.now())
				.permitSyncedAt(permitSyncedAt)
				.build();
		DrugCache saved = drugCacheRepository.save(created);
		return saved != null ? saved : created;
	}

	private DrugDurCache upsertDurCache(
			String itemSeq,
			DurSafetyBundle bundle,
			DrugDurCache existing
	) {
		String ageTabooContent = summarizeDurContents(bundle.ageTaboos(), false);
		String elderlyCautionContent = summarizeDurContents(bundle.elderlyCautions(), false);
		String pregnancyTabooContent = summarizeDurContents(bundle.pregnancyTaboos(), true);
		String dosageCautionContent = summarizeDurContents(bundle.dosageCautions(), false);
		String durationCautionContent = summarizeDurContents(bundle.durationCautions(), false);
		String splitCautionContent = summarizeDurContents(bundle.splitCautions(), false);

		String efficacyGroupCode = extractFirstNonBlank(bundle.efficacyDuplications(), MfdsDurItem::durSeq);
		String efficacyGroupName = extractFirstNonBlank(bundle.efficacyDuplications(), MfdsDurItem::effectName);
		if (!hasText(efficacyGroupCode) && hasText(efficacyGroupName)) {
			efficacyGroupCode = efficacyGroupName;
		}

		List<DurContraindicatedTarget> contraindicatedItems = toContraindicatedTargets(
				bundle.concomitantContraindications()
		);
		Map<String, Object> rawPayload = buildDurRawPayload(bundle);

		if (existing != null) {
			existing.updateDurData(
					ageTabooContent,
					elderlyCautionContent,
					pregnancyTabooContent,
					dosageCautionContent,
					durationCautionContent,
					splitCautionContent,
					efficacyGroupCode,
					efficacyGroupName,
					contraindicatedItems,
					rawPayload
			);
			DrugDurCache saved = drugDurCacheRepository.save(existing);
			return saved != null ? saved : existing;
		}

		DrugDurCache created = DrugDurCache.builder()
				.itemSeq(itemSeq)
				.ageTabooContent(ageTabooContent)
				.elderlyCautionContent(elderlyCautionContent)
				.pregnancyTabooContent(pregnancyTabooContent)
				.dosageCautionContent(dosageCautionContent)
				.durationCautionContent(durationCautionContent)
				.splitCautionContent(splitCautionContent)
				.efficacyGroupCode(efficacyGroupCode)
				.efficacyGroupName(efficacyGroupName)
				.contraindicatedItems(contraindicatedItems)
				.rawPayload(rawPayload)
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		DrugDurCache saved = drugDurCacheRepository.save(created);
		return saved != null ? saved : created;
	}

	private List<DrugWarningResponse> evaluateWarnings(
			DrugCache drugCache,
			DrugDurCache durCache,
			Profile profile,
			List<Medication> activeMedications,
			Map<String, DrugDurCache> peerDurCaches
	) {
		if (profile == null) {
			return List.of();
		}
		if (durCache == null && (activeMedications == null || activeMedications.isEmpty())) {
			return drugSafetyWarningEvaluator.evaluate(drugCache, profile);
		}
		return drugSafetyWarningEvaluator.evaluate(
				drugCache,
				durCache,
				profile,
				activeMedications,
				peerDurCaches
		);
	}

	private Map<String, DrugDurCache> findDurCacheMapByMedications(List<Medication> medications) {
		if (medications == null || medications.isEmpty()) {
			return Map.of();
		}
		List<String> itemSeqs = medications.stream()
				.map(Medication::getDrugCache)
				.filter(cache -> cache != null && hasText(cache.getItemSeq()))
				.map(DrugCache::getItemSeq)
				.distinct()
				.toList();
		return findDurCacheMapByItemSeqs(itemSeqs);
	}

	/**
	 * 다건 품목기준코드에 해당하는 DUR 캐시를 배치 조회하여 itemSeq 기준 맵으로 반환한다.
	 */
	public Map<String, DrugDurCache> findDurCacheMapByItemSeqs(Collection<String> itemSeqs) {
		if (itemSeqs == null || itemSeqs.isEmpty()) {
			return Map.of();
		}
		List<String> normalized = itemSeqs.stream()
				.filter(DrugService::hasText)
				.map(String::trim)
				.distinct()
				.toList();
		if (normalized.isEmpty()) {
			return Map.of();
		}
		List<DrugDurCache> caches = drugDurCacheRepository.findByItemSeqIn(normalized);
		if (caches == null || caches.isEmpty()) {
			return Map.of();
		}
		return caches.stream().collect(Collectors.toMap(
				DrugDurCache::getItemSeq,
				Function.identity(),
				(first, ignored) -> first
		));
	}

	private DrugSearchItemResponse toSearchItemResponse(MfdsPermitListItem permitItem, DrugCache localCache) {
		Long cacheId = localCache != null ? localCache.getId() : null;
		String itemSeq = permitItem.itemSeq().trim();
		String itemName = firstNonBlank(
				cleanNullable(permitItem.itemName()),
				localCache != null ? localCache.getItemName() : null,
				itemSeq
		);
		String entpName = firstNonBlank(
				cleanNullable(permitItem.entpName()),
				localCache != null ? localCache.getEntpName() : null,
				null
		);
		String etcOtcName = firstNonBlank(
				cleanNullable(permitItem.spcltyPblc()),
				localCache != null ? localCache.getEtcOtcName() : null,
				null
		);
		String mainIngredient = firstNonBlank(
				cleanNullable(permitItem.itemIngrName()),
				localCache != null ? localCache.getMainIngredient() : null,
				null
		);
		String chart = localCache != null ? localCache.getChart() : null;
		String efcyQesitm = localCache != null ? localCache.getEfcyQesitm() : null;
		String itemImageUrl = firstNonBlank(
				localCache != null ? cleanNullable(localCache.getItemImageUrl()) : null,
				cleanNullable(permitItem.bigPrdtImgUrl()),
				null
		);
		DrugDataSource dataSource = resolveSearchDataSource(localCache);

		return new DrugSearchItemResponse(
				cacheId,
				itemSeq,
				itemName,
				entpName,
				etcOtcName,
				mainIngredient,
				chart,
				efcyQesitm,
				itemImageUrl,
				dataSource
		);
	}

	private DrugDataSource resolveSearchDataSource(DrugCache localCache) {
		if (localCache == null) {
			return DrugDataSource.PERMIT_INFO;
		}
		if (localCache.getDataSource() == DrugDataSource.EASY_DRUG) {
			return DrugDataSource.HYBRID;
		}
		return localCache.getDataSource();
	}

	private DrugDataSource resolveDataSource(boolean hasPermit, boolean hasEasy) {
		if (hasPermit && hasEasy) {
			return DrugDataSource.HYBRID;
		}
		if (hasPermit) {
			return DrugDataSource.PERMIT_INFO;
		}
		return DrugDataSource.EASY_DRUG;
	}

	private Optional<PageResponse<DrugSearchItemResponse>> readSearchCache(String cacheKey) {
		if (stringRedisTemplate == null) {
			return Optional.empty();
		}
		try {
			ValueOperations<String, String> ops = stringRedisTemplate.opsForValue();
			if (ops == null) {
				return Optional.empty();
			}
			String rawJson = ops.get(cacheKey);
			if (!hasText(rawJson)) {
				return Optional.empty();
			}
			PageResponse<DrugSearchItemResponse> cached = jsonMapper.readValue(
					rawJson,
					new TypeReference<PageResponse<DrugSearchItemResponse>>() {
					}
			);
			return Optional.ofNullable(cached);
		} catch (RuntimeException ex) {
			log.debug("Redis 의약품 검색 캐시 조회 실패(fail-open 진행): key={}", cacheKey, ex);
			return Optional.empty();
		}
	}

	private void writeSearchCache(String cacheKey, PageResponse<DrugSearchItemResponse> pageResponse) {
		if (stringRedisTemplate == null || pageResponse == null) {
			return;
		}
		try {
			ValueOperations<String, String> ops = stringRedisTemplate.opsForValue();
			if (ops == null) {
				return;
			}
			String serialized = jsonMapper.writeValueAsString(pageResponse);
			ops.set(cacheKey, serialized, Duration.ofHours(SEARCH_CACHE_TTL_HOURS));
		} catch (RuntimeException ex) {
			log.debug("Redis 의약품 검색 캐시 저장 실패(fail-open 무시): key={}", cacheKey, ex);
		}
	}

	private String buildSearchCacheKey(
			String keyword,
			String etcOtc,
			boolean includeCanceled,
			int page,
			int size
	) {
		return SEARCH_CACHE_KEY_PREFIX
				+ keyword.toLowerCase(Locale.ROOT)
				+ ":" + etcOtc
				+ ":" + includeCanceled
				+ ":" + page
				+ ":" + size;
	}

	private String normalizeEtcOtcFilter(String etcOtc) {
		if (!hasText(etcOtc)) {
			return FILTER_ALL;
		}
		String upper = etcOtc.trim().toUpperCase(Locale.ROOT);
		if (!FILTER_ALL.equals(upper) && !FILTER_ETC.equals(upper) && !FILTER_OTC.equals(upper)) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"의약품 구분 필터(etcOtc)는 ALL, ETC, OTC 중 하나여야 합니다."
			);
		}
		return upper;
	}

	private boolean matchesEtcOtc(String rawEtcOtcName, String filter) {
		if (FILTER_ALL.equals(filter)) {
			return true;
		}
		if (!hasText(rawEtcOtcName)) {
			return false;
		}
		if (FILTER_ETC.equals(filter)) {
			return rawEtcOtcName.contains("전문");
		}
		return rawEtcOtcName.contains("일반");
	}

	private boolean isCanceledStatus(String cancelName) {
		return hasText(cancelName) && !"정상".equals(cancelName.trim());
	}

	private long adjustFilteredTotalElements(
			int page,
			int size,
			int externalTotalCount,
			int rawCount,
			int filteredCount,
			int droppedCount
	) {
		if (page == 0 && rawCount < size) {
			return filteredCount;
		}
		return Math.max(filteredCount, (long) externalTotalCount - droppedCount);
	}

	private boolean isDrugFresh(DrugCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = resolveCacheTtlHours();
		return cache.getLastSyncedAt().isAfter(OffsetDateTime.now().minusHours(ttlHours));
	}

	private boolean isDurFresh(DrugDurCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = mfdsDurProperties != null && mfdsDurProperties.cacheTtlHours() > 0
				? mfdsDurProperties.cacheTtlHours()
				: DEFAULT_CACHE_TTL_HOURS;
		return cache.getLastSyncedAt().isAfter(OffsetDateTime.now().minusHours(ttlHours));
	}

	private long resolveCacheTtlHours() {
		long easyTtl = mfdsEasyDrugProperties != null ? mfdsEasyDrugProperties.cacheTtlHours() : 0L;
		long permitTtl = mfdsPermitProperties != null ? mfdsPermitProperties.cacheTtlHours() : 0L;
		long ttl = permitTtl > 0 ? permitTtl : easyTtl;
		return ttl > 0 ? ttl : DEFAULT_CACHE_TTL_HOURS;
	}

	private static String summarizeDurContents(List<MfdsDurItem> items, boolean includeGrade) {
		if (items == null || items.isEmpty()) {
			return null;
		}
		Set<String> lines = new LinkedHashSet<>();
		for (MfdsDurItem item : items) {
			if (item == null) {
				continue;
			}
			String content = cleanNullable(item.prohbtContent());
			String remark = cleanNullable(item.remark());
			String part = hasText(content) ? content : remark;
			if (!hasText(part)) {
				part = cleanNullable(item.typeName());
			}
			if (!hasText(part)) {
				continue;
			}
			if (includeGrade && hasText(item.grade())) {
				lines.add(item.grade().trim() + ": " + part);
			} else {
				lines.add(part);
			}
		}
		return lines.isEmpty() ? null : String.join(" / ", lines);
	}

	private static String extractFirstNonBlank(
			List<MfdsDurItem> items,
			Function<MfdsDurItem, String> extractor
	) {
		if (items == null || items.isEmpty()) {
			return null;
		}
		for (MfdsDurItem item : items) {
			if (item == null) {
				continue;
			}
			String val = cleanNullable(extractor.apply(item));
			if (hasText(val)) {
				return val;
			}
		}
		return null;
	}

	private static List<DurContraindicatedTarget> toContraindicatedTargets(List<MfdsDurItem> items) {
		if (items == null || items.isEmpty()) {
			return List.of();
		}
		List<DurContraindicatedTarget> targets = new ArrayList<>(items.size());
		for (MfdsDurItem item : items) {
			if (item == null) {
				continue;
			}
			targets.add(new DurContraindicatedTarget(
					cleanNullable(item.mixtureItemSeq()),
					cleanNullable(item.mixtureItemName()),
					cleanNullable(item.mixtureIngrCode()),
					cleanNullable(item.mixtureIngrName()),
					cleanNullable(item.prohbtContent()),
					cleanNullable(item.remark())
			));
		}
		return targets;
	}

	private static Map<String, Object> buildDurRawPayload(DurSafetyBundle bundle) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("concomitantCount", sizeOf(bundle.concomitantContraindications()));
		payload.put("ageTabooCount", sizeOf(bundle.ageTaboos()));
		payload.put("pregnancyTabooCount", sizeOf(bundle.pregnancyTaboos()));
		payload.put("dosageCautionCount", sizeOf(bundle.dosageCautions()));
		payload.put("durationCautionCount", sizeOf(bundle.durationCautions()));
		payload.put("elderlyCautionCount", sizeOf(bundle.elderlyCautions()));
		payload.put("efficacyDuplicationCount", sizeOf(bundle.efficacyDuplications()));
		payload.put("splitCautionCount", sizeOf(bundle.splitCautions()));
		return payload;
	}

	private static int sizeOf(Collection<?> list) {
		return list == null ? 0 : list.size();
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

	private static String firstNonBlank(String... candidates) {
		for (String candidate : candidates) {
			if (hasText(candidate)) {
				return candidate.trim();
			}
		}
		return null;
	}

	private static String cleanNullable(String raw) {
		return hasText(raw) ? raw.trim() : null;
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}

	private record FetchOutcome<T>(T value, RuntimeException error) {

		static <T> FetchOutcome<T> present(T value) {
			return new FetchOutcome<>(value, null);
		}

		static <T> FetchOutcome<T> empty() {
			return new FetchOutcome<>(null, null);
		}

		static <T> FetchOutcome<T> error(RuntimeException error) {
			return new FetchOutcome<>(null, error);
		}

		boolean isPresent() {
			return value != null;
		}

		boolean isError() {
			return error != null;
		}

		Optional<T> optionalValue() {
			return Optional.ofNullable(value);
		}
	}

	private record Tier2FetchResult(
			FetchOutcome<MfdsPermitListItem> permitListOutcome,
			FetchOutcome<MfdsPermitDetailItem> fallbackPermitDetailOutcome,
			FetchOutcome<MfdsDrugItem> fallbackEasyOutcome,
			FetchOutcome<DurSafetyBundle> durOutcome
	) {
	}
}
