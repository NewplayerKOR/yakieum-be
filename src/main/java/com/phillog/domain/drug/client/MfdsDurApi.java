package com.phillog.domain.drug.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * 식약처 '의약품안전사용서비스(DUR)품목정보(DURPrdlstInfoService03)' 9종 OpenAPI 인터페이스.
 * 전 오퍼레이션이 camelCase 파라미터(itemSeq, itemName, ingrCode, typeName)를 사용한다.
 */
@HttpExchange
public interface MfdsDurApi {

	/**
	 * DUR 품목정보 기본 조회 (GET /getDurPrdlstInfoList03).
	 */
	@GetExchange("/getDurPrdlstInfoList03")
	String getDurProductInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam("type") String type
	);

	/**
	 * 1. 병용금기 품목정보 조회 (GET /getUsjntTabooInfoList03).
	 */
	@GetExchange("/getUsjntTabooInfoList03")
	String getUsjntTabooInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 2. 특정연령대금기 품목정보 조회 (GET /getSpcifyAgrdeTabooInfoList03).
	 */
	@GetExchange("/getSpcifyAgrdeTabooInfoList03")
	String getSpcifyAgrdeTabooInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 3. 임부금기 품목정보 조회 (GET /getPwnmTabooInfoList03).
	 */
	@GetExchange("/getPwnmTabooInfoList03")
	String getPwnmTabooInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 4. 용량주의 품목정보 조회 (GET /getCpctyAtentInfoList03).
	 */
	@GetExchange("/getCpctyAtentInfoList03")
	String getCpctyAtentInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 5. 투여기간주의 품목정보 조회 (GET /getMdctnPdAtentInfoList03).
	 */
	@GetExchange("/getMdctnPdAtentInfoList03")
	String getMdctnPdAtentInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 6. 노인주의 품목정보 조회 (GET /getOdsnAtentInfoList03).
	 */
	@GetExchange("/getOdsnAtentInfoList03")
	String getOdsnAtentInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 7. 효능군중복 품목정보 조회 (GET /getEfcyDplctInfoList03).
	 */
	@GetExchange("/getEfcyDplctInfoList03")
	String getEfcyDplctInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);

	/**
	 * 8. 서방정분할주의 품목정보 조회 (GET /getSeobangjeongPartitnAtentInfoList03).
	 */
	@GetExchange("/getSeobangjeongPartitnAtentInfoList03")
	String getSeobangjeongPartitnAtentInfoList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "ingrCode", required = false) String ingrCode,
			@RequestParam(value = "typeName", required = false) String typeName,
			@RequestParam("type") String type
	);
}
