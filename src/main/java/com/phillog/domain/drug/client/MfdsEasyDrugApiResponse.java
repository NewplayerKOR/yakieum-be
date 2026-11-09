package com.phillog.domain.drug.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 식약처 의약품개요정보(e약은요) OpenAPI JSON 응답 매핑 모델 (IROS_239 가이드 기준).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MfdsEasyDrugApiResponse(
		Header header,
		Body body
) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Header(
			String resultCode,
			String resultMsg
	) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Body(
			Integer pageNo,
			Integer totalCount,
			Integer numOfRows,
			List<MfdsDrugItem> items
	) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record MfdsDrugItem(
			String entpName,
			String itemName,
			String itemSeq,
			String efcyQesitm,
			String useMethodQesitm,
			String atpnWarnQesitm,
			String atpnQesitm,
			String intrcQesitm,
			String seQesitm,
			String depositMethodQesitm,
			String openDe,
			String updateDe,
			String itemImage
	) {

		/**
		 * PostgreSQL 18 JSONB(DrugCache.rawPayload)에 원본 응답 필드를 보존하기 위한 Map 변환.
		 */
		public Map<String, Object> toRawPayloadMap() {
			Map<String, Object> map = new LinkedHashMap<>();
			putIfNotNull(map, "entpName", entpName);
			putIfNotNull(map, "itemName", itemName);
			putIfNotNull(map, "itemSeq", itemSeq);
			putIfNotNull(map, "efcyQesitm", efcyQesitm);
			putIfNotNull(map, "useMethodQesitm", useMethodQesitm);
			putIfNotNull(map, "atpnWarnQesitm", atpnWarnQesitm);
			putIfNotNull(map, "atpnQesitm", atpnQesitm);
			putIfNotNull(map, "intrcQesitm", intrcQesitm);
			putIfNotNull(map, "seQesitm", seQesitm);
			putIfNotNull(map, "depositMethodQesitm", depositMethodQesitm);
			putIfNotNull(map, "openDe", openDe);
			putIfNotNull(map, "updateDe", updateDe);
			putIfNotNull(map, "itemImage", itemImage);
			return map;
		}

		private static void putIfNotNull(Map<String, Object> map, String key, Object value) {
			if (value != null) {
				map.put(key, value);
			}
		}
	}
}
