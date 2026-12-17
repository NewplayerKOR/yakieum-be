package com.yakieum.domain.medication.dto;

import java.util.List;

/**
 * 처방전·약봉투 OCR 등록 초안 목록과 매칭 약품 대상 자동 DUR 사전 점검 결과를 반환하는 응답 DTO이다 (API_SPEC.md 14.4절).
 */
public record PrescriptionOcrDraftResponse(
		String provider,
		List<PrescriptionOcrDraftItemResponse> items,
		MedicationDurCheckResponse durCheck
) {
}
