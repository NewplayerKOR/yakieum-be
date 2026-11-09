package com.phillog.domain.drug.dto;

import com.phillog.domain.drug.entity.DrugCache;

/**
 * 식약처 e약은요 의약품 검색 결과 항목 응답 DTO (API_SPEC.md 6.1절).
 */
public record DrugSearchItemResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String entpName,
		String efcyQesitm,
		String itemImageUrl
) {

	public static DrugSearchItemResponse from(DrugCache drugCache) {
		return new DrugSearchItemResponse(
				drugCache.getId(),
				drugCache.getItemSeq(),
				drugCache.getItemName(),
				drugCache.getEntpName(),
				drugCache.getEfcyQesitm(),
				drugCache.getItemImageUrl()
		);
	}
}
