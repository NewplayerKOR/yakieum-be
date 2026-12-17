package com.yakieum.domain.drug.client;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 식약처 'DUR 품목정보({@code DURPrdlstInfoService03})' 응답 DTO와
 * 임상 안전성 8종 묶음 모델을 모아 둔 컨테이너 클래스이다.
 */
public final class MfdsDurModels {

	private MfdsDurModels() {
	}

	/**
	 * DUR 9종 오퍼레이션의 공통 필드와 병용금기·임부금기·효능군중복 등 확장 필드를 통합 매핑하는 레코드이다.
	 * 오퍼레이션과 응답 버전에 따라 대문자 {@code SNAKE_CASE}, {@code camelCase},
	 * 유사 성분 키({@code INGR_NAME}/{@code INGR_KOR_NAME} 등)가 혼재하므로 {@link JsonAlias}로 호환성을 유지한다.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record MfdsDurItem(
			@JsonProperty("ITEM_SEQ") @JsonAlias("itemSeq") String itemSeq,
			@JsonProperty("ITEM_NAME") @JsonAlias("itemName") String itemName,
			@JsonProperty("ENTP_NAME") @JsonAlias("entpName") String entpName,
			@JsonProperty("TYPE_NAME") @JsonAlias("typeName") String typeName,
			@JsonProperty("INGR_CODE") @JsonAlias("ingrCode") String ingrCode,
			@JsonProperty("INGR_NAME") @JsonAlias({"INGR_KOR_NAME", "ingrName"}) String ingrName,
			@JsonProperty("PROHBT_CONTENT") @JsonAlias("prohbtContent") String prohbtContent,
			@JsonProperty("REMARK") @JsonAlias("remark") String remark,
			@JsonProperty("MIXTURE_ITEM_SEQ") @JsonAlias("mixtureItemSeq") String mixtureItemSeq,
			@JsonProperty("MIXTURE_ITEM_NAME") @JsonAlias("mixtureItemName") String mixtureItemName,
			@JsonProperty("MIXTURE_INGR_CODE") @JsonAlias("mixtureIngrCode") String mixtureIngrCode,
			@JsonProperty("MIXTURE_INGR_KOR_NAME") @JsonAlias({"MIXTURE_INGR_NAME", "mixtureIngrKorName"}) String mixtureIngrName,
			@JsonProperty("DUR_SEQ") @JsonAlias("durSeq") String durSeq,
			@JsonProperty("EFFECT_NAME") @JsonAlias("effectName") String effectName,
			@JsonProperty("CLASS_NAME") @JsonAlias("className") String className,
			@JsonProperty("GRADE") @JsonAlias("grade") String grade,
			@JsonProperty("NOTIFICATION_DATE") @JsonAlias("notificationDate") String notificationDate
	) {
	}

	/**
	 * 단일 품목기준코드({@code itemSeq})에 대해 병렬 조회한 DUR 임상 안전성 8종 묶음 결과 레코드이다.
	 * 일부 오퍼레이션이 부분 실패한 경우 해당 카테고리 슬롯에는 빈 목록이 담긴다.
	 */
	public record DurSafetyBundle(
			List<MfdsDurItem> concomitantContraindications,
			List<MfdsDurItem> ageTaboos,
			List<MfdsDurItem> pregnancyTaboos,
			List<MfdsDurItem> dosageCautions,
			List<MfdsDurItem> durationCautions,
			List<MfdsDurItem> elderlyCautions,
			List<MfdsDurItem> efficacyDuplications,
			List<MfdsDurItem> splitCautions
	) {
	}
}
