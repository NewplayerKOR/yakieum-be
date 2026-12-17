package com.yakieum.domain.drug.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * {@link DrugDurCache}의 {@code contraindicatedItems} JSONB 배열 원소로 저장되는 DUR 병용금기 상대 의약품·성분 정보이다.
 * 향후 스키마 확장이나 식약처 응답 필드 변경 시 기존 캐시 역직렬화가 실패하지 않도록 알 수 없는 속성은 무시한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DurContraindicatedTarget(
		String mixtureItemSeq,
		String mixtureItemName,
		String mixtureIngrCode,
		String mixtureIngrName,
		String prohbtContent,
		String remark
) {
}
