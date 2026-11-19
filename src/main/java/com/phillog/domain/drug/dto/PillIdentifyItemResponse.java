package com.phillog.domain.drug.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

/**
 * 식약처 낱알 식별 검색 결과 항목 응답 DTO (API_SPEC.md 14.1절).
 */
public record PillIdentifyItemResponse(
		@JsonAlias({"ITEM_SEQ", "itemSeq"})
		String itemSeq,
		@JsonAlias({"ITEM_NAME", "itemName"})
		String itemName,
		@JsonAlias({"ENTP_NAME", "entpName"})
		String entpName,
		@JsonAlias({"DRUG_SHAPE", "drugShape"})
		String drugShape,
		@JsonAlias({"COLOR_CLASS1", "colorClass1"})
		String colorClass1,
		@JsonAlias({"COLOR_CLASS2", "colorClass2"})
		String colorClass2,
		@JsonAlias({"PRINT_FRONT", "printFront"})
		String printFront,
		@JsonAlias({"PRINT_BACK", "printBack"})
		String printBack,
		@JsonAlias({"CHART", "chart"})
		String chart,
		@JsonAlias({"CLASS_NAME", "className"})
		String className,
		@JsonAlias({"ITEM_IMAGE", "itemImageUrl"})
		String itemImageUrl
) {
}
