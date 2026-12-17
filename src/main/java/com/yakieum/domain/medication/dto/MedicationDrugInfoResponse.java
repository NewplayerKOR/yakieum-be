package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.entity.DrugCache;

/**
 * 복용 약물에 연동된 식약처 공공데이터 의약품 요약 정보 응답 DTO이다 (API_SPEC.md 7.1절).
 */
public record MedicationDrugInfoResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String etcOtcName,
		String itemImageUrl
) {

	/**
	 * 전문·일반의약품 구분({@code etcOtcName})을 생략하는 기존 4인자 호출부 호환용 보조 생성자이다.
	 */
	public MedicationDrugInfoResponse(
			Long drugCacheId,
			String itemSeq,
			String itemName,
			String itemImageUrl
	) {
		this(drugCacheId, itemSeq, itemName, null, itemImageUrl);
	}

	/**
	 * {@link DrugCache} 엔티티를 요약 DTO로 변환한다(수기 등록 약물로 {@code drugCache}가 {@code null}이면 {@code null}을 반환한다).
	 */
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
