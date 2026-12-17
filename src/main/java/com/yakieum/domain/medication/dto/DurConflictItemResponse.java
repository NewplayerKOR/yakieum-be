package com.yakieum.domain.medication.dto;

/**
 * 다건 약물 DUR 사전 점검 시 감지된 상호 충돌(병용금기·효능군중복) 요약 항목 응답 DTO이다 (API_SPEC.md 7.3절).
 *
 * <p>{@code existingMedication}이 {@code true}이면 기존 복용 중인 활성 약물과의 충돌({@code targetMedicationId} 포함)을,
 * {@code false}이면 동시 점검 후보 약물 간 상호 충돌을 나타낸다.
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
