package com.phillog.domain.medication.dto;

import com.phillog.domain.drug.dto.DrugSearchItemResponse;

/**
 * OCR 추출 약품 후보와 매칭된 식약처 의약품 요약 DTO (API_SPEC.md 14.4절).
 */
public record OcrMatchedDrugResponse(
		String itemSeq,
		String itemName,
		String entpName,
		String etcOtcName
) {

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
