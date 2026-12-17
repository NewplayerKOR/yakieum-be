package com.yakieum.domain.drug.dto;

/**
 * 프로필 연령대·임부 여부·알레르기 메모와 DUR 안전성 캐시를 바탕으로 산출한 맞춤형 의약품 주의 경고 응답 DTO이다
 * (API_SPEC.md 6.2, 7.1, 7.3절).
 *
 * <p>{@code conflictingMedicationId}·{@code conflictingItemSeq}·{@code conflictingItemName}은 병용금기나
 * 효능군중복처럼 다른 약물과의 교차 충돌이 발생한 경우에만 채워지며, 미등록 신규 처방 후보 간 충돌이면
 * {@code conflictingMedicationId}는 null이다.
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
	 * 심각도·출처·충돌 약물 필드 확장 이전의 3인자 호출 호환성을 유지하기 위한 보조 생성자이다.
	 */
	public DrugWarningResponse(String type, String target, String message) {
		this(type, null, null, target, message, null, null, null);
	}
}
