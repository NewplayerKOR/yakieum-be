package com.phillog.domain.drug.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.phillog.domain.drug.entity.DrugDurCache;

/**
 * 의약품 상세 응답 내 DUR 8대 안전성 요약 DTO (API_SPEC.md 6.2절).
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
