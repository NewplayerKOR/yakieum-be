package com.phillog.domain.drug.dto;

import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;

/**
 * 식약처 의약품 제품 허가정보 + e약은요 통합 검색 결과 항목 응답 DTO (API_SPEC.md 6.1절).
 */
public record DrugSearchItemResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String entpName,
		String etcOtcName,
		String mainIngredient,
		String chart,
		String efcyQesitm,
		String itemImageUrl,
		DrugDataSource dataSource
) {

	/**
	 * 기존 6-인자 호출 호환용 보조 생성자.
	 */
	public DrugSearchItemResponse(
			Long drugCacheId,
			String itemSeq,
			String itemName,
			String entpName,
			String efcyQesitm,
			String itemImageUrl
	) {
		this(
				drugCacheId,
				itemSeq,
				itemName,
				entpName,
				null,
				null,
				null,
				efcyQesitm,
				itemImageUrl,
				DrugDataSource.EASY_DRUG
		);
	}

	public static DrugSearchItemResponse from(DrugCache drugCache) {
		return new DrugSearchItemResponse(
				drugCache.getId(),
				drugCache.getItemSeq(),
				drugCache.getItemName(),
				drugCache.getEntpName(),
				drugCache.getEtcOtcName(),
				drugCache.getMainIngredient(),
				drugCache.getChart(),
				drugCache.getEfcyQesitm(),
				drugCache.getItemImageUrl(),
				drugCache.getDataSource()
		);
	}
}
