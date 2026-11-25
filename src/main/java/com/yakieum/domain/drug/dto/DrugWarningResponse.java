package com.yakieum.domain.drug.dto;

/**
 * 프로필 연령대·임부여부·DUR 병용금기·효능군중복·알레르기 기반 맞춤형 의약품 주의 배지 응답 DTO (API_SPEC.md 6.2, 7.1, 7.3절).
 */
public record DrugWarningResponse(
		String type,
		String severity,
		String source,
		String target,
		String message,
		Long conflictingMedicationId,
		String conflictingItemSeq,
		String conflictingItemName
) {

	/**
	 * 기존 3-인자 호출 호환용 보조 생성자.
	 */
	public DrugWarningResponse(String type, String target, String message) {
		this(type, null, null, target, message, null, null, null);
	}
}
