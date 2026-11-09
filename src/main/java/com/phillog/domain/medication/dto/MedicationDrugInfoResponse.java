package com.phillog.domain.medication.dto;

import com.phillog.domain.drug.entity.DrugCache;

/**
 * 복용 약물에 연동된 식약처 공공데이터 의약품 요약 정보 DTO (API_SPEC.md 7.1절).
 */
public record MedicationDrugInfoResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String itemImageUrl
) {

	public static MedicationDrugInfoResponse from(DrugCache drugCache) {
		if (drugCache == null) {
			return null;
		}
		return new MedicationDrugInfoResponse(
				drugCache.getId(),
				drugCache.getItemSeq(),
				drugCache.getItemName(),
				drugCache.getItemImageUrl()
		);
	}
}
