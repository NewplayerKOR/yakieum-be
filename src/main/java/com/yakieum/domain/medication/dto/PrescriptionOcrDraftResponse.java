package com.yakieum.domain.medication.dto;

import java.util.List;

/**
 * 처방전·약봉투 OCR 등록 초안 및 자동 DUR 사전 점검 응답 DTO (API_SPEC.md 14.4절).
 */
public record PrescriptionOcrDraftResponse(
		String provider,
		List<PrescriptionOcrDraftItemResponse> items,
		MedicationDurCheckResponse durCheck
) {
}
