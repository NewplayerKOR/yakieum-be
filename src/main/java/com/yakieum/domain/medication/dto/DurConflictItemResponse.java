package com.yakieum.domain.medication.dto;

/**
 * 다건 약물 DUR 사전 점검 시 감지된 상호 충돌(병용금기·효능군중복) 요약 항목 DTO (API_SPEC.md 7.3절).
 */
public record DurConflictItemResponse(
		String type,
		String severity,
		String sourceItemSeq,
		String sourceItemName,
		Long targetMedicationId,
		String targetItemSeq,
		String targetItemName,
		boolean existingMedication,
		String message
) {
}
