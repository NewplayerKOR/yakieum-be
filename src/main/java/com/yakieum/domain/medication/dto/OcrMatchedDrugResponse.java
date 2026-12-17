package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.dto.DrugSearchItemResponse;

/**
 * OCR 추출 약품 후보와 식약처 의약품 검색 결과를 매칭한 요약 응답 DTO이다 (API_SPEC.md 14.4절).
 */
public record OcrMatchedDrugResponse(
		String itemSeq,
		String itemName,
		String entpName,
		String etcOtcName
) {

	/**
	 * 의약품 검색 결과 항목을 OCR 매칭 요약 DTO로 변환한다({@code drug}가 {@code null}이면 {@code null}을 반환한다).
	 */
	public static OcrMatchedDrugResponse from(DrugSearchItemResponse drug) {
		if (drug == null) {
			return null;
		}
		return new OcrMatchedDrugResponse(
				drug.itemSeq(),
				drug.itemName(),
				drug.entpName(),
				drug.etcOtcName()
		);
	}
}
