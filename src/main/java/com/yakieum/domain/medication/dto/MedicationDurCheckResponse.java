package com.yakieum.domain.medication.dto;

import java.util.List;

/**
 * 다건 약물 등록 전 일괄 DUR 사전 안전 점검 응답 DTO (API_SPEC.md 7.3절).
 */
public record MedicationDurCheckResponse(
		Long profileId,
		int checkedCount,
		int activeMedicationCount,
		boolean hasDangerWarning,
		boolean hasWarning,
		String consultationNotice,
		List<DurConflictItemResponse> conflicts,
		List<DurCheckItemResponse> items
) {
}
