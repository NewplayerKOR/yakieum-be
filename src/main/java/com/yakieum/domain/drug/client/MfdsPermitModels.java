package com.yakieum.domain.drug.client;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 식약처 '의약품 제품 허가정보(DrugPrdtPrmsnInfoService08)' 응답 DTO 모음.
 */
public final class MfdsPermitModels {

	private MfdsPermitModels() {
	}

	/**
	 * 의약품 제품 허가 목록(getDrugPrdtPrmsnInq08) 단건 항목.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record MfdsPermitListItem(
			@JsonProperty("ITEM_SEQ") @JsonAlias("itemSeq") String itemSeq,
			@JsonProperty("ITEM_NAME") @JsonAlias("itemName") String itemName,
			@JsonProperty("ENTP_NAME") @JsonAlias("entpName") String entpName,
			@JsonProperty("SPCLTY_PBLC") @JsonAlias({"ETC_OTC_CODE", "etcOtcCode"}) String spcltyPblc,
			@JsonProperty("BIG_PRDT_IMG_URL") @JsonAlias("bigPrdtImgUrl") String bigPrdtImgUrl,
			@JsonProperty("CANCEL_NAME") @JsonAlias("cancelName") String cancelName,
			@JsonProperty("ITEM_INGR_NAME") @JsonAlias("itemIngrName") String itemIngrName,
			@JsonProperty("PRDUCT_TYPE") @JsonAlias("prductType") String prductType,
			@JsonProperty("ITEM_PERMIT_DATE") @JsonAlias("itemPermitDate") String itemPermitDate
	) {

		public boolean isCanceled() {
			if (cancelName == null || cancelName.isBlank()) {
				return false;
			}
			String normalized = cancelName.trim();
			return !"정상".equals(normalized);
		}
	}

	/**
	 * 의약품 제품 허가 상세(getDrugPrdtPrmsnDtlInq08) 단건 항목.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record MfdsPermitDetailItem(
			@JsonProperty("ITEM_SEQ") @JsonAlias("itemSeq") String itemSeq,
			@JsonProperty("ITEM_NAME") @JsonAlias("itemName") String itemName,
			@JsonProperty("ENTP_NAME") @JsonAlias("entpName") String entpName,
			@JsonProperty("ETC_OTC_CODE") @JsonAlias({"SPCLTY_PBLC", "etcOtcCode"}) String etcOtcCode,
			@JsonProperty("CHART") @JsonAlias("chart") String chart,
			@JsonProperty("MAIN_ITEM_INGR") @JsonAlias({"ITEM_INGR_NAME", "mainItemIngr"}) String mainItemIngr,
			@JsonProperty("CANCEL_NAME") @JsonAlias("cancelName") String cancelName,
			@JsonProperty("STORAGE_METHOD") @JsonAlias("storageMethod") String storageMethod,
			@JsonProperty("EE_DOC_DATA") @JsonAlias("eeDocData") String eeDocData,
			@JsonProperty("UD_DOC_DATA") @JsonAlias("udDocData") String udDocData,
			@JsonProperty("NB_DOC_DATA") @JsonAlias("nbDocData") String nbDocData,
			@JsonProperty("PN_DOC_DATA") @JsonAlias("pnDocData") String pnDocData,
			@JsonProperty("VALID_TERM") @JsonAlias("validTerm") String validTerm
	) {

		/**
		 * PostgreSQL JSONB(DrugCache.permitRawPayload) 보존용 Map 변환.
		 */
		public Map<String, Object> toRawPayloadMap() {
			Map<String, Object> map = new LinkedHashMap<>();
			putIfNotNull(map, "ITEM_SEQ", itemSeq);
			putIfNotNull(map, "ITEM_NAME", itemName);
			putIfNotNull(map, "ENTP_NAME", entpName);
			putIfNotNull(map, "ETC_OTC_CODE", etcOtcCode);
			putIfNotNull(map, "CHART", chart);
			putIfNotNull(map, "MAIN_ITEM_INGR", mainItemIngr);
			putIfNotNull(map, "CANCEL_NAME", cancelName);
			putIfNotNull(map, "STORAGE_METHOD", storageMethod);
			putIfNotNull(map, "EE_DOC_DATA", eeDocData);
			putIfNotNull(map, "UD_DOC_DATA", udDocData);
			putIfNotNull(map, "NB_DOC_DATA", nbDocData);
			putIfNotNull(map, "PN_DOC_DATA", pnDocData);
			putIfNotNull(map, "VALID_TERM", validTerm);
			return map;
		}
	}

	/**
	 * 의약품 주성분 상세(getDrugPrdtMcpnDtlInq08) 단건 항목.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record MfdsPermitIngredientItem(
			@JsonProperty("ITEM_SEQ") @JsonAlias({"Item_seq", "itemSeq"}) String itemSeq,
			@JsonProperty("PRDUCT") @JsonAlias({"Prduct", "ITEM_NAME"}) String prduct,
			@JsonProperty("MTRAL_NM") @JsonAlias("mtralNm") String mtralNm,
			@JsonProperty("MTRAL_CODE") @JsonAlias("mtralCode") String mtralCode,
			@JsonProperty("QNT") @JsonAlias("qnt") String qnt,
			@JsonProperty("INGD_UNIT_CD") @JsonAlias("ingdUnitCd") String ingdUnitCd
	) {
	}

	private static void putIfNotNull(Map<String, Object> map, String key, Object value) {
		if (value != null) {
			map.put(key, value);
		}
	}
}
