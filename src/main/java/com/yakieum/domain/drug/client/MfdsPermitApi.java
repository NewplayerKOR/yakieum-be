package com.yakieum.domain.drug.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * 식약처 '의약품 제품 허가정보({@code DrugPrdtPrmsnInfoService08})' 3종 OpenAPI를 선언하는
 * {@link HttpExchange} 인터페이스이다.
 * 오퍼레이션마다 상이한 Swagger 쿼리 파라미터 명명 규칙({@code item_name}/{@code prdlst_Stdr_code},
 * {@code item_seq}, {@code Item_seq}/{@code Prduct})을 명세 원형 그대로 매핑한다.
 * {@code body.items}가 배열·단건 객체·빈 문자열로 달라지는 다형성 JSON 응답을 정규화하기 위해
 * 원본 JSON 문자열({@link String})을 그대로 반환한다.
 */
@HttpExchange
public interface MfdsPermitApi {

	/**
	 * 의약품 제품 허가 목록을 조회한다({@code GET /getDrugPrdtPrmsnInq08}).
	 * 품목기준코드 파라미터명이 {@code item_seq}가 아닌 {@code prdlst_Stdr_code}임에 유의한다.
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
	 * 의약품 제품 허가 상세를 조회한다({@code GET /getDrugPrdtPrmsnDtlInq08}).
	 * {@code snake_case} 파라미터({@code item_seq}, {@code item_name})를 사용한다.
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
	 * 의약품 제품 주성분 상세를 조회한다({@code GET /getDrugPrdtMcpnDtlInq08}).
	 * 첫 글자가 대문자인 파라미터({@code Item_seq}, {@code Prduct})를 사용하므로 대소문자를 변경하지 않는다.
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
