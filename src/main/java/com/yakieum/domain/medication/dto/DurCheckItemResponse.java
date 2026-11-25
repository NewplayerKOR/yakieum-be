package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import java.util.List;

/**
 * 다건 약물 DUR 사전 점검의 개별 품목별 안전 경고 결과 DTO (API_SPEC.md 7.3절).
 */
public record DurCheckItemResponse(
		String itemSeq,
		String itemName,
		String etcOtcName,
		List<DrugWarningResponse> warnings
) {
}
