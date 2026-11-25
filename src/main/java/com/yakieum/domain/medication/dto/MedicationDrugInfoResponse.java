package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.entity.DrugCache;

/**
 * 복용 약물에 연동된 식약처 공공데이터 의약품 요약 정보 DTO (API_SPEC.md 7.1절).
 */
public record MedicationDrugInfoResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String etcOtcName,
		String itemImageUrl
) {

	/**
	 * 기존 4-인자 호출 호환용 보조 생성자.
	 */
	public MedicationDrugInfoResponse(
			Long drugCacheId,
			String itemSeq,
			String itemName,
			String itemImageUrl
	) {
		this(drugCacheId, itemSeq, itemName, null, itemImageUrl);
	}

	public static MedicationDrugInfoResponse from(DrugCache drugCache) {
		if (drugCache == null) {
			return null;
		}
		return new MedicationDrugInfoResponse(
				drugCache.getId(),
				drugCache.getItemSeq(),
				drugCache.getItemName(),
				drugCache.getEtcOtcName(),
				drugCache.getItemImageUrl()
		);
	}
}
