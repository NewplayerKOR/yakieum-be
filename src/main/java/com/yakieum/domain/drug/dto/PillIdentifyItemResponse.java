package com.yakieum.domain.drug.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

/**
 * 식약처 낱알식별 검색 결과 단건 응답 DTO이다 (API_SPEC.md 14.1절).
 *
 * <p>식약처 공공데이터 OpenAPI의 대문자 스네이크 케이스 응답({@code ITEM_SEQ}, {@code ITEM_IMAGE} 등)을
 * 직접 역직렬화하는 동시에, REST API 응답과 Redis 캐시 직렬화에서는 camelCase 필드를 공용으로 사용하기 위해
 * 각 필드에 {@link JsonAlias}를 선언한다.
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
