package com.yakieum.domain.drug.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 식약처 의약품개요정보(e약은요) OpenAPI JSON 응답을 매핑하는 최상위 레코드이다(IROS_239 가이드 기준).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MfdsEasyDrugApiResponse(
		Header header,
		Body body
) {

	/**
	 * 공공데이터포털 응답 헤더({@code resultCode}, {@code resultMsg})를 매핑하는 레코드이다.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Header(
			String resultCode,
			String resultMsg
	) {
	}

	/**
	 * 페이징 메타데이터와 e약은요 의약품 개요 목록({@code items})을 담는 응답 본문 레코드이다.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Body(
			Integer pageNo,
			Integer totalCount,
			Integer numOfRows,
			List<MfdsDrugItem> items
	) {
	}

	/**
	 * e약은요 단건 의약품 항목으로, 기본 식별 정보와 환자 친화적 복약 안내 문항 7종
	 * (효능·용법·주의경고·주의사항·상호작용·부작용·보관법)을 매핑한다.
	 */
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
		 * PostgreSQL 18 JSONB({@code DrugCache.rawPayload})에 원본 응답 필드를 보존하기 위해
		 * {@code null}이 아닌 필드만 순서가 유지되는 {@link Map}으로 변환한다.
		 *
		 * @return 필드 순서가 보존된 원본 페이로드 맵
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
