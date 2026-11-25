package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.DrugDetailResponse;
import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.service.DrugSyncModels.DetailEvaluationContext;
import com.yakieum.domain.drug.service.DrugSyncModels.Tier2FetchResult;
import com.yakieum.domain.drug.service.DrugSyncModels.Tier3FetchResult;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/**
 * 식약처 제품 허가정보(DrugPrdtPrmsnInfoService08) · e약은요(DrbEasyDrugInfoService) ·
 * DUR(DURPrdlstInfoService03) 하이브리드 의약품 검색, 병렬 동기화 및 안전성 평가 파사드 서비스.
 * 외부 HTTP I/O 구간에는 DB 트랜잭션을 열지 않고, 조회·Upsert만 DrugCachePersistenceService의 짧은 트랜잭션으로 실행한다.
 */
@Service
@RequiredArgsConstructor
public class DrugService {

	private static final int MIN_KEYWORD_LENGTH = 2;
	private static final int DEFAULT_PAGE_SIZE = 10;
	private static final int MAX_PAGE_SIZE = 50;
	private static final String FILTER_ALL = "ALL";
	private static final String FILTER_ETC = "ETC";
	private static final String FILTER_OTC = "OTC";

	private final DrugSearchCacheService drugSearchCacheService;
	private final DrugSyncOrchestrator drugSyncOrchestrator;
	private final DrugCachePersistenceService drugCachePersistenceService;
	private final DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;

	/**
	 * 기본 검색 필터(ALL, 허가취소 제외)로 의약품을 통합 검색한다.
	 */
	public PageResponse<DrugSearchItemResponse> searchDrugs(String keyword, int page, int size) {
		return searchDrugs(keyword, FILTER_ALL, false, page, size);
	}

	/**
	 * 제품명 키워드로 식약처 제품 허가 목록(getDrugPrdtPrmsnInq08)을 검색하고,
	 * Redis 검색 캐시(TTL 6h) 및 로컬 e약은요 요약/이미지를 결합해 반환한다 (GET /api/v1/drugs/search).
	 */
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

		String cacheKey = drugSearchCacheService.buildSearchCacheKey(
				normalizedKeyword,
				normalizedEtcOtc,
				includeCanceled,
				safePage,
				safeSize
		);
		Optional<PageResponse<DrugSearchItemResponse>> cachedSearch =
				drugSearchCacheService.readSearchCache(cacheKey);
		if (cachedSearch.isPresent()) {
			return cachedSearch.get();
		}

		try {
			MfdsPageResult<MfdsPermitListItem> permitResult = drugSyncOrchestrator.searchPermitList(
					normalizedKeyword,
					safePage + 1,
					safeSize
			);

			if (permitResult == null || permitResult.items().isEmpty()) {
				PageResponse<DrugSearchItemResponse> emptyPage = PageResponse.from(Page.empty(pageable));
				drugSearchCacheService.writeSearchCache(cacheKey, emptyPage);
				return emptyPage;
			}

			List<MfdsPermitListItem> filteredItems = permitResult.items().stream()
					.filter(item -> hasText(item.itemSeq()))
					.filter(item -> includeCanceled || !item.isCanceled())
					.filter(item -> matchesEtcOtc(item.spcltyPblc(), normalizedEtcOtc))
					.toList();

			List<DrugSearchItemResponse> content = drugCachePersistenceService
					.upsertLightweightPermitItemsAndBuildResponses(filteredItems);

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
			drugSearchCacheService.writeSearchCache(cacheKey, resultPage);
			return resultPage;
		} catch (BusinessException ex) {
			if (ex.getErrorCode() == ErrorCode.DRUG_EXTERNAL_API_ERROR) {
				Page<DrugCache> fallbackPage = drugCachePersistenceService.findFallbackSearchPage(
						normalizedKeyword,
						pageable
				);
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
	public DrugDetailResponse getDrugDetail(Long userId, String itemSeq, Long profileId) {
		if (itemSeq == null || itemSeq.isBlank()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT);
		}

		Profile targetProfile = null;
		if (profileId != null) {
			targetProfile = drugCachePersistenceService.validateProfileViewerOrAbove(profileId, userId);
		}

		String normalizedItemSeq = itemSeq.trim();
		DrugCache drugCache = getOrSyncDrugCacheByItemSeq(normalizedItemSeq);
		DetailEvaluationContext context = drugCachePersistenceService.loadDetailEvaluationContext(
				normalizedItemSeq,
				targetProfile
		);

		List<DrugWarningResponse> warnings = evaluateWarnings(
				drugCache,
				context.durCache(),
				targetProfile,
				context.activeMedications(),
				context.peerDurCaches()
		);
		return DrugDetailResponse.of(drugCache, context.durCache(), warnings);
	}

	/**
	 * Tier 3 의약품 상세 동기화 (GET /api/v1/drugs/{itemSeq}):
	 * 로컬 DrugCache가 미존재하거나 Tier 1/2 경량 요약 상태일 때만 외부 API를 병렬 동기화해 상세 본문을 채우며,
	 * 이미 상세 완결된 캐시가 TTL 만료된 경우에는 기존 캐시를 즉시 반환하고 백그라운드에서 비동기 갱신(SWR)한다.
	 */
	public DrugCache getOrSyncDrugCacheByItemSeq(String itemSeq) {
		String normalizedItemSeq = itemSeq.trim();
		Optional<DrugCache> cachedDrugOpt = drugCachePersistenceService.findDrugCacheByItemSeq(normalizedItemSeq);
		Optional<DrugDurCache> cachedDurOpt = drugCachePersistenceService.findDurCacheByItemSeq(normalizedItemSeq);

		boolean detailComplete = cachedDrugOpt.isPresent() && !cachedDrugOpt.get().isLightweightSummary();
		boolean drugFresh = cachedDrugOpt.isPresent() && drugSyncOrchestrator.isDrugFresh(cachedDrugOpt.get());
		boolean durPresent = cachedDurOpt.isPresent();
		boolean durFresh = durPresent && drugSyncOrchestrator.isDurFresh(cachedDurOpt.get());

		if (detailComplete) {
			if (drugFresh && durFresh) {
				return cachedDrugOpt.get();
			}
			if (drugFresh && !durPresent) {
				drugSyncOrchestrator.syncDurBestEffort(normalizedItemSeq, null);
				return cachedDrugOpt.get();
			}
			if (!durPresent) {
				drugSyncOrchestrator.syncDurBestEffort(normalizedItemSeq, null);
				drugSyncOrchestrator.triggerBackgroundSwrRefresh(normalizedItemSeq, !drugFresh, false);
			} else {
				drugSyncOrchestrator.triggerBackgroundSwrRefresh(normalizedItemSeq, !drugFresh, !durFresh);
			}
			return cachedDrugOpt.get();
		}

		if (durPresent && !durFresh) {
			drugSyncOrchestrator.triggerBackgroundSwrRefresh(normalizedItemSeq, false, true);
		}

		String existingImageUrl = cachedDrugOpt.map(DrugCache::getItemImageUrl).orElse(null);
		Tier3FetchResult fetched = drugSyncOrchestrator.fetchTier3ExternalData(
				normalizedItemSeq,
				durPresent,
				existingImageUrl
		);

		Optional<MfdsPermitDetailItem> permitOpt = fetched.permitOutcome().optionalValue();
		Optional<MfdsDrugItem> easyOpt = fetched.easyOutcome().optionalValue();

		if (permitOpt.isEmpty() && easyOpt.isEmpty() && cachedDrugOpt.isEmpty()) {
			if (fetched.permitOutcome().isError() || fetched.easyOutcome().isError()) {
				throw new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR);
			}
			throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
		}

		return drugCachePersistenceService.persistTier3SyncResult(
				normalizedItemSeq,
				permitOpt,
				easyOpt,
				fetched.durOutcome().optionalValue(),
				fetched.fallbackPermitImage()
		);
	}

	/**
	 * Tier 2 경량 단건 동기화 (복용 약물 등록 및 단건 DUR 점검용).
	 */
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
	 * Tier 2 다건 후보 일괄 경량·병렬 동기화 (POST .../medications/dur-check).
	 */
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

		Map<String, DrugCache> existingDrugMap =
				drugCachePersistenceService.findDrugCacheMapByItemSeqs(normalizedSeqs);
		Map<String, DrugDurCache> existingDurMap =
				drugCachePersistenceService.findDurCacheMapByItemSeqs(normalizedSeqs);

		List<String> seqsNeedingSync = new ArrayList<>();
		for (String seq : normalizedSeqs) {
			DrugCache existingDrug = existingDrugMap.get(seq);
			DrugDurCache existingDur = existingDurMap.get(seq);

			boolean drugExpiredDetail = existingDrug != null
					&& !existingDrug.isLightweightSummary()
					&& !drugSyncOrchestrator.isDrugFresh(existingDrug);
			boolean durExpired = existingDur != null && !drugSyncOrchestrator.isDurFresh(existingDur);
			if (drugExpiredDetail || durExpired) {
				drugSyncOrchestrator.triggerBackgroundSwrRefresh(seq, drugExpiredDetail, durExpired);
			}

			if (existingDrug == null || existingDur == null) {
				seqsNeedingSync.add(seq);
			}
		}

		if (seqsNeedingSync.isEmpty()) {
			Map<String, DrugCache> orderedCachedResult = new LinkedHashMap<>(normalizedSeqs.size());
			for (String seq : normalizedSeqs) {
				orderedCachedResult.put(seq, existingDrugMap.get(seq));
			}
			return orderedCachedResult;
		}

		Map<String, Tier2FetchResult> fetchedBySeq = drugSyncOrchestrator.fetchTier2Batch(
				seqsNeedingSync,
				existingDrugMap.keySet(),
				existingDurMap.keySet()
		);

		return drugCachePersistenceService.persistTier2SyncResults(normalizedSeqs, fetchedBySeq);
	}

	/**
	 * 품목기준코드 단건 DUR 캐시를 조회하거나 만료 시 SWR 비동기 갱신(또는 미캐시 시 동기화)한다 (best-effort 폴백 포함).
	 */
	public Optional<DrugDurCache> getOrSyncDurCacheByItemSeq(String itemSeq) {
		if (!hasText(itemSeq)) {
			return Optional.empty();
		}
		String normalized = itemSeq.trim();
		Optional<DrugDurCache> cachedOpt = drugCachePersistenceService.findDurCacheByItemSeq(normalized);
		if (cachedOpt.isPresent()) {
			if (drugSyncOrchestrator.isDurFresh(cachedOpt.get())) {
				return cachedOpt;
			}
			drugSyncOrchestrator.triggerBackgroundSwrRefresh(normalized, false, true);
			return cachedOpt;
		}
		return drugSyncOrchestrator.syncDurBestEffort(normalized, null);
	}

	/**
	 * 다건 품목기준코드에 해당하는 DUR 캐시를 배치 조회하여 itemSeq 기준 맵으로 반환한다.
	 */
	public Map<String, DrugDurCache> findDurCacheMapByItemSeqs(Collection<String> itemSeqs) {
		return drugCachePersistenceService.findDurCacheMapByItemSeqs(itemSeqs);
	}

	boolean isSwrInFlight(String itemSeq) {
		return drugSyncOrchestrator.isSwrInFlight(itemSeq);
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

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
