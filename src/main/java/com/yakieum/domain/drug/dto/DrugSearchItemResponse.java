package com.yakieum.domain.drug.dto;

import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;

/**
 * 식약처 제품 허가정보와 e약은요 로컬 캐시 요약을 결합한 의약품 검색 결과 단건 응답 DTO이다 (API_SPEC.md 6.1절).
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
	 * 허가정보 확장 필드 도입 이전의 6인자 호출 코드와 테스트 호환성을 유지하기 위한 보조 생성자이다.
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
