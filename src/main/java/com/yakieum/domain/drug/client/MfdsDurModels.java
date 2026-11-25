package com.yakieum.domain.drug.client;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 식약처 'DUR 품목정보(DURPrdlstInfoService03)' 응답 DTO 모음.
 */
public final class MfdsDurModels {

	private MfdsDurModels() {
	}

	/**
	 * DUR 9종 오퍼레이션 공통/확장 응답 항목.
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
	 * 단일 품목기준코드(itemSeq)에 대한 DUR 임상 안전성 8종 조회 묶음 결과.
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
