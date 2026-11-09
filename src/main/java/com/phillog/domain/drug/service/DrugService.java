package com.phillog.domain.drug.service;

import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsEasyDrugClient.MfdsSearchResult;
import com.phillog.domain.drug.client.MfdsEasyDrugProperties;
import com.phillog.domain.drug.dto.DrugDetailResponse;
import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 식약처 e약은요 의약품 검색, 로컬 DB(drug_caches) Upsert 캐싱 및 상세·주의사항 조회 서비스.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DrugService {

	private static final int MIN_KEYWORD_LENGTH = 2;
	private static final int DEFAULT_PAGE_SIZE = 10;
	private static final int MAX_PAGE_SIZE = 50;
	private static final long DEFAULT_CACHE_TTL_HOURS = 168L;

	private final DrugCacheRepository drugCacheRepository;
	private final MfdsEasyDrugClient mfdsEasyDrugClient;
	private final MfdsEasyDrugProperties mfdsEasyDrugProperties;
	private final DrugSafetyWarningEvaluator drugSafetyWarningEvaluator;
	private final ProfileAccessValidator profileAccessValidator;

	/**
	 * 제품명 키워드로 의약품을 검색하고 로컬 DB에 Upsert 캐싱한 뒤 페이지네이션 결과를 반환한다 (GET /api/v1/drugs/search).
	 */
	@Transactional
	public PageResponse<DrugSearchItemResponse> searchDrugs(String keyword, int page, int size) {
		if (keyword == null || keyword.trim().length() < MIN_KEYWORD_LENGTH) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"의약품 검색어는 최소 2자 이상이어야 합니다."
			);
		}

		String normalizedKeyword = keyword.trim();
		int safePage = Math.max(page, 0);
		int safeSize = (size <= 0 || size > MAX_PAGE_SIZE) ? DEFAULT_PAGE_SIZE : size;
		Pageable pageable = PageRequest.of(safePage, safeSize);

		Page<DrugCache> cachedPage = drugCacheRepository
				.findByItemNameContainingIgnoreCaseOrderByItemNameAsc(normalizedKeyword, pageable);

		if (!cachedPage.isEmpty() && isAllFresh(cachedPage.getContent())) {
			return PageResponse.from(cachedPage.map(DrugSearchItemResponse::from));
		}

		try {
			MfdsSearchResult externalResult = mfdsEasyDrugClient.searchByItemName(
					normalizedKeyword,
					safePage + 1,
					safeSize
			);

			if (externalResult.items().isEmpty()) {
				return PageResponse.from(cachedPage.map(DrugSearchItemResponse::from));
			}

			List<DrugSearchItemResponse> syncedItems = new ArrayList<>(externalResult.items().size());
			for (MfdsDrugItem item : externalResult.items()) {
				if (item.itemSeq() != null && !item.itemSeq().isBlank()) {
					DrugCache saved = upsertDrugCache(item);
					syncedItems.add(DrugSearchItemResponse.from(saved));
				}
			}

			Page<DrugSearchItemResponse> resultPage = new PageImpl<>(
					syncedItems,
					pageable,
					externalResult.totalCount()
			);
			return PageResponse.from(resultPage);
		} catch (BusinessException ex) {
			if (ex.getErrorCode() == ErrorCode.DRUG_EXTERNAL_API_ERROR && !cachedPage.isEmpty()) {
				return PageResponse.from(cachedPage.map(DrugSearchItemResponse::from));
			}
			throw ex;
		}
	}

	/**
	 * 품목기준코드(itemSeq)로 의약품 상세 정보 및 프로필 맞춤형 주의 배지를 조회한다 (GET /api/v1/drugs/{itemSeq}).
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

		DrugCache drugCache = getOrSyncDrugCacheByItemSeq(itemSeq.trim());
		List<DrugWarningResponse> warnings = drugSafetyWarningEvaluator.evaluate(drugCache, targetProfile);
		return DrugDetailResponse.of(drugCache, warnings);
	}

	/**
	 * 품목기준코드로 로컬 캐시를 우선 조회하고, 미존재 또는 만료 시 식약처 OpenAPI를 통해 동기화하여 반환한다.
	 */
	@Transactional
	public DrugCache getOrSyncDrugCacheByItemSeq(String itemSeq) {
		String normalizedItemSeq = itemSeq.trim();
		Optional<DrugCache> cachedOpt = drugCacheRepository.findByItemSeq(normalizedItemSeq);

		if (cachedOpt.isPresent() && isFresh(cachedOpt.get())) {
			return cachedOpt.get();
		}

		try {
			Optional<MfdsDrugItem> fetchedOpt = mfdsEasyDrugClient.findByItemSeq(normalizedItemSeq);
			if (fetchedOpt.isPresent()) {
				return upsertDrugCache(fetchedOpt.get());
			}
			if (cachedOpt.isPresent()) {
				return cachedOpt.get();
			}
			throw new BusinessException(ErrorCode.DRUG_NOT_FOUND);
		} catch (BusinessException ex) {
			if (ex.getErrorCode() == ErrorCode.DRUG_EXTERNAL_API_ERROR && cachedOpt.isPresent()) {
				return cachedOpt.get();
			}
			throw ex;
		}
	}

	private DrugCache upsertDrugCache(MfdsDrugItem item) {
		String itemSeq = item.itemSeq().trim();
		String itemName = item.itemName() != null ? item.itemName().trim() : itemSeq;
		String entpName = item.entpName() != null ? item.entpName().trim() : null;
		String efcy = MfdsEasyDrugClient.cleanHtmlText(item.efcyQesitm());
		String useMethod = MfdsEasyDrugClient.cleanHtmlText(item.useMethodQesitm());
		String atpnWarn = MfdsEasyDrugClient.cleanHtmlText(item.atpnWarnQesitm());
		String atpn = MfdsEasyDrugClient.cleanHtmlText(item.atpnQesitm());
		String intrc = MfdsEasyDrugClient.cleanHtmlText(item.intrcQesitm());
		String se = MfdsEasyDrugClient.cleanHtmlText(item.seQesitm());
		String depositMethod = MfdsEasyDrugClient.cleanHtmlText(item.depositMethodQesitm());
		String itemImageUrl = (item.itemImage() != null && !item.itemImage().isBlank())
				? item.itemImage().trim()
				: null;

		Optional<DrugCache> existingOpt = drugCacheRepository.findByItemSeq(itemSeq);
		if (existingOpt.isPresent()) {
			DrugCache existing = existingOpt.get();
			existing.updateSyncedData(
					itemName,
					entpName,
					efcy,
					useMethod,
					atpnWarn,
					atpn,
					intrc,
					se,
					depositMethod,
					itemImageUrl,
					item.toRawPayloadMap()
			);
			return existing;
		}

		DrugCache created = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName(itemName)
				.entpName(entpName)
				.efcyQesitm(efcy)
				.useMethodQesitm(useMethod)
				.atpnWarnQesitm(atpnWarn)
				.atpnQesitm(atpn)
				.intrcQesitm(intrc)
				.seQesitm(se)
				.depositMethodQesitm(depositMethod)
				.itemImageUrl(itemImageUrl)
				.rawPayload(item.toRawPayloadMap())
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		return drugCacheRepository.save(created);
	}

	private boolean isAllFresh(List<DrugCache> caches) {
		for (DrugCache cache : caches) {
			if (!isFresh(cache)) {
				return false;
			}
		}
		return true;
	}

	private boolean isFresh(DrugCache cache) {
		if (cache.getLastSyncedAt() == null) {
			return false;
		}
		long ttlHours = mfdsEasyDrugProperties.cacheTtlHours() > 0
				? mfdsEasyDrugProperties.cacheTtlHours()
				: DEFAULT_CACHE_TTL_HOURS;
		OffsetDateTime expirationThreshold = OffsetDateTime.now().minusHours(ttlHours);
		return cache.getLastSyncedAt().isAfter(expirationThreshold);
	}
}
