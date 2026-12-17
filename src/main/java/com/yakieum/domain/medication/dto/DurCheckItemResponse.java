package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import java.util.List;

/**
 * 다건 약물 DUR 사전 점검에서 개별 후보 품목별 안전 경고 결과를 담는 응답 DTO이다 (API_SPEC.md 7.3절).
 */
public record DurCheckItemResponse(
		String itemSeq,
		String itemName,
		String etcOtcName,
		List<DrugWarningResponse> warnings
) {
}
