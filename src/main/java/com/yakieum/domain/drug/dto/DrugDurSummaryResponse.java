package com.yakieum.domain.drug.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yakieum.domain.drug.entity.DrugDurCache;

/**
 * 의약품 상세 응답에 포함되는 단일 품목 기준 DUR 안전성 요약 DTO이다 (API_SPEC.md 6.2절).
 *
 * <p>DUR 8대 항목 중 병용금기는 프로필 복용 약물과의 교차 검증을 거쳐 경고 목록({@link DrugWarningResponse})으로
 * 노출하므로, 이 요약 객체는 단일 품목 자체의 6종 주의 플래그와 효능군명·노인주의·임부금기 원문을 전달한다.
 * 값이 없는 선택 문자열 필드는 {@code NON_NULL} 직렬화로 응답에서 생략한다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DrugDurSummaryResponse(
		boolean hasAgeTaboo,
		boolean hasElderlyCaution,
		boolean hasPregnancyTaboo,
		boolean hasDosageCaution,
		boolean hasDurationCaution,
		boolean hasSplitCaution,
		String efficacyGroupName,
		String elderlyCautionContent,
		String pregnancyTabooContent
) {

	/**
	 * {@link DrugDurCache} 엔티티를 요약 응답 DTO로 변환한다. DUR 캐시가 없으면 null을 반환한다.
	 */
	public static DrugDurSummaryResponse from(DrugDurCache durCache) {
		if (durCache == null) {
			return null;
		}
		return new DrugDurSummaryResponse(
				hasText(durCache.getAgeTabooContent()),
				hasText(durCache.getElderlyCautionContent()),
				hasText(durCache.getPregnancyTabooContent()),
				hasText(durCache.getDosageCautionContent()),
				hasText(durCache.getDurationCautionContent()),
				hasText(durCache.getSplitCautionContent()),
				durCache.getEfficacyGroupName(),
				durCache.getElderlyCautionContent(),
				durCache.getPregnancyTabooContent()
		);
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
