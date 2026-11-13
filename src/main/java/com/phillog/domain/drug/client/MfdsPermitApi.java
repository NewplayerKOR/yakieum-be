package com.phillog.domain.drug.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * 식약처 '의약품 제품 허가정보(DrugPrdtPrmsnInfoService08)' OpenAPI Declarative HTTP Client 인터페이스.
 * 오퍼레이션별 상이한 파라미터 케이스(snake_case / prdlst_Stdr_code / Pascal_snake_case)를 Swagger 명세대로 매핑한다.
 */
@HttpExchange
public interface MfdsPermitApi {

	/**
	 * 의약품 제품 허가 목록 조회 (GET /getDrugPrdtPrmsnInq08).
	 */
	@GetExchange("/getDrugPrdtPrmsnInq08")
	String getPermitList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "item_name", required = false) String itemName,
			@RequestParam(value = "prdlst_Stdr_code", required = false) String itemSeq,
			@RequestParam("type") String type
	);

	/**
	 * 의약품 제품 허가 상세 조회 (GET /getDrugPrdtPrmsnDtlInq08).
	 */
	@GetExchange("/getDrugPrdtPrmsnDtlInq08")
	String getPermitDetail(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "item_seq", required = false) String itemSeq,
			@RequestParam(value = "item_name", required = false) String itemName,
			@RequestParam("type") String type
	);

	/**
	 * 의약품 제품 주성분 상세 조회 (GET /getDrugPrdtMcpnDtlInq08).
	 */
	@GetExchange("/getDrugPrdtMcpnDtlInq08")
	String getMainIngredients(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "Item_seq", required = false) String itemSeq,
			@RequestParam(value = "Prduct", required = false) String productName,
			@RequestParam("type") String type
	);
}
