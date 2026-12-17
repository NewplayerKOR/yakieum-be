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
 * 식약처 제품 허가정보(DrugPrdtPrmsnInfoService08)·e약은요(DrbEasyDrugInfoService)·DUR(DURPrdlstInfoService03)
 * 기반 하이브리드 의약품 검색, Tier 1~3 계층 동기화, 맞춤형 안전성 평가를 조율하는 파사드 서비스이다.
 *
 * <p>조회 계층은 L1 Redis({@link DrugSearchCacheService}) → L2 PostgreSQL({@code pg_trgm} 로컬 캐시) →
 * L3 식약처 3종 OpenAPI로 구성한다. 외부 HTTP I/O 구간에서는 DB 트랜잭션을 열지 않아 소형
 * {@code HikariCP(pool=5)} 커넥션 풀 고갈을 방지하며, 만료된 캐시는 기존 데이터를 즉시 반환한 뒤
 * 백그라운드 SWR(Stale-While-Revalidate) 갱신을 비동기로 트리거해 응답 지연을 분리한다.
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
	 * 제품명 키워드로 식약처 의약품을 통합 검색한다 (GET /api/v1/drugs/search).
	 * L1 Redis 캐시를 우선 조회하고, 미스 시 트랜잭션 밖에서 L3 식약처 허가 목록 API를 호출해
	 * 로컬 {@link DrugCache}에 경량 Upsert한 뒤 기존 e약은요 요약·이미지를 결합해 반환한다.
	 * 외부 API 오류가 발생하면 L2 PostgreSQL({@code pg_trgm} GIN 인덱스) 로컬 캐시로 폴백한다.
	 */
	public PageResponse<DrugSearchItemResponse> searchDrugs(
			String keyword,
			String etcOtc,
			boolean includeCanceled,
			int page,
			int size
	) {
		// 1. 검색어 길이·구분 필터·페이지 범위를 검증하고 정규화한다.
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

		// 2. L1 Redis 검색 캐시를 먼저 확인해 히트 시 외부 API와 DB 호출 없이 즉시 반환한다.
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

		// 3. L3 식약처 허가 목록 API를 트랜잭션 외부에서 조회하고, 결과를 필터링·경량 Upsert한 뒤 Redis에 캐싱한다.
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
			// 4. 외부 API 장애 시 L2 PostgreSQL 로컬 캐시로 폴백한다. 임시 장애 응답이므로 Redis에는 저장하지 않는다.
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
	 * 품목기준코드(itemSeq)로 의약품 상세 정보(허가정보·e약은요·DUR 요약)와 프로필 맞춤형 주의 경고를 조회한다.
	 * {@code profileId}가 전달되면 뷰어 이상 접근 권한을 먼저 검증한 뒤 활성 복용 약물과의 교차 검증까지 수행한다.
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
	 * Tier 3 의약품 상세 동기화를 수행한다 (GET /api/v1/drugs/{itemSeq}).
	 *
	 * <p>L2 로컬 캐시가 상세 완결 상태이면 만료 여부와 관계없이 즉시 반환하고, 만료된 항목만 백그라운드 SWR로
	 * 비동기 갱신한다. 캐시가 없거나 Tier 1/2 경량 요약 상태일 때만 트랜잭션 밖에서 L3 식약처 3종 API를 병렬 호출해
	 * 상세 본문을 채운 뒤 단일 짧은 쓰기 트랜잭션으로 영속화한다.
	 */
	public DrugCache getOrSyncDrugCacheByItemSeq(String itemSeq) {
		// 1. L2 로컬 DrugCache·DrugDurCache 상태와 TTL 신선도를 확인한다.
		String normalizedItemSeq = itemSeq.trim();
		Optional<DrugCache> cachedDrugOpt = drugCachePersistenceService.findDrugCacheByItemSeq(normalizedItemSeq);
		Optional<DrugDurCache> cachedDurOpt = drugCachePersistenceService.findDurCacheByItemSeq(normalizedItemSeq);

		boolean detailComplete = cachedDrugOpt.isPresent() && !cachedDrugOpt.get().isLightweightSummary();
		boolean drugFresh = cachedDrugOpt.isPresent() && drugSyncOrchestrator.isDrugFresh(cachedDrugOpt.get());
		boolean durPresent = cachedDurOpt.isPresent();
		boolean durFresh = durPresent && drugSyncOrchestrator.isDurFresh(cachedDurOpt.get());

		// 2. 상세 본문이 이미 채워진 캐시라면 즉시 응답하고, 미적재 DUR만 동기 보완하거나 만료 항목은 SWR로 넘긴다.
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

		// 3. 상세 본문이 없는 경량 캐시·미캐시 품목은 트랜잭션 밖에서 L3 식약처 3종 API를 병렬 수집한다.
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

		// 4. 외부 I/O 완료 후 짧은 단일 쓰기 트랜잭션으로 병합·Upsert한다.
		return drugCachePersistenceService.persistTier3SyncResult(
				normalizedItemSeq,
				permitOpt,
				easyOpt,
				fetched.durOutcome().optionalValue(),
				fetched.fallbackPermitImage()
		);
	}

	/**
	 * 복용 약물 등록이나 단건 DUR 점검에 필요한 Tier 2 경량 의약품·DUR 캐시를 확보해 반환한다.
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
	 * 다건 처방 후보 품목에 대한 Tier 2 일괄 경량·병렬 동기화를 수행한다 (POST .../medications/dur-check).
	 * 이미 적재된 만료 캐시는 백그라운드 SWR로 위임하고, 의약품 또는 DUR 캐시가 누락된 품목만 추려
	 * 트랜잭션 밖에서 병렬 수집한 뒤 단일 쓰기 트랜잭션으로 영속화한다.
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

		// 1. 기존 의약품·DUR 캐시를 IN 배치 조회해 만료 항목은 SWR로 넘기고 미적재 품목만 추린다.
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

		// 2. 모든 품목이 이미 로컬에 있으면 외부 호출 없이 요청 순서를 유지해 즉시 반환한다.
		if (seqsNeedingSync.isEmpty()) {
			Map<String, DrugCache> orderedCachedResult = new LinkedHashMap<>(normalizedSeqs.size());
			for (String seq : normalizedSeqs) {
				orderedCachedResult.put(seq, existingDrugMap.get(seq));
			}
			return orderedCachedResult;
		}

		// 3. 미적재 품목만 트랜잭션 밖에서 병렬 수집한 뒤 단일 짧은 쓰기 트랜잭션으로 Upsert한다.
		Map<String, Tier2FetchResult> fetchedBySeq = drugSyncOrchestrator.fetchTier2Batch(
				seqsNeedingSync,
				existingDrugMap.keySet(),
				existingDurMap.keySet()
		);

		return drugCachePersistenceService.persistTier2SyncResults(normalizedSeqs, fetchedBySeq);
	}

	/**
	 * 단건 품목기준코드의 DUR 캐시를 조회한다.
	 * 캐시가 존재하면 만료 시 백그라운드 SWR만 트리거하고 즉시 반환하며, 미캐시일 때만 best-effort 동기화를 시도한다.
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

	/**
	 * 식약처 API가 허가취소·전문/일반 필터링을 서버 측에서 지원하지 않아 애플리케이션 후처리로 탈락한 건수를 반영해
	 * 총 건수 추정치를 보정한다. 첫 페이지 원본 건수가 페이지 크기 미만이면 전체가 한 페이지에 수렴하므로 필터링 결과를 그대로 쓴다.
	 */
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
