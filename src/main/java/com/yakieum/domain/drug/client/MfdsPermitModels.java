package com.yakieum.domain.drug.client;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 식약처 '의약품 제품 허가정보({@code DrugPrdtPrmsnInfoService08})' 3종 오퍼레이션의 응답 DTO를 모아 둔 컨테이너 클래스이다.
 * 오퍼레이션과 응답 버전에 따라 필드명({@code SPCLTY_PBLC}/{@code ETC_OTC_CODE}, {@code MAIN_ITEM_INGR}/{@code ITEM_INGR_NAME})과
 * 케이스가 달라지므로 {@link JsonAlias}로 역직렬화 호환성을 확보한다.
 */
public final class MfdsPermitModels {

	private MfdsPermitModels() {
	}

	/**
	 * 의약품 제품 허가 목록({@code getDrugPrdtPrmsnInq08}) 단건 항목 레코드이다.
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

		/**
		 * 허가 상태명({@code cancelName})을 기준으로 취소·취하·만료 등 비정상 품목 여부를 판별한다.
		 * {@code cancelName}이 비어 있으면 상태 누락 응답으로 보아 취소로 단정하지 않고 {@code false}를 반환하며,
		 * 값이 존재하는 경우 {@code "정상"} 외의 모든 상태명을 취소 품목으로 간주한다.
		 *
		 * @return 허가 취소·비정상 상태이면 {@code true}, 정상이거나 상태가 비어 있으면 {@code false}
		 */
		public boolean isCanceled() {
			if (cancelName == null || cancelName.isBlank()) {
				return false;
			}
			String normalized = cancelName.trim();
			return !"정상".equals(normalized);
		}
	}

	/**
	 * 의약품 제품 허가 상세({@code getDrugPrdtPrmsnDtlInq08}) 단건 항목 레코드이다.
	 * 효능효과({@code eeDocData}), 용법용량({@code udDocData}), 주의사항({@code nbDocData}),
	 * 복약지도({@code pnDocData}) 필드는 XML {@code <DOC>} 원문으로 수신되어 {@link MfdsXmlDocParser}로 정제한다.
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
		 * PostgreSQL JSONB({@code DrugCache.permitRawPayload})에 허가 상세 원본 필드를 보존하기 위해
		 * {@code null}이 아닌 필드만 순서가 유지되는 {@link Map}으로 변환한다.
		 *
		 * @return 필드 순서가 보존된 허가 상세 원본 페이로드 맵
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
	 * 의약품 주성분 상세({@code getDrugPrdtMcpnDtlInq08}) 단건 항목 레코드이다.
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
