package com.yakieum.domain.drug.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * 식약처 의약품개요정보(e약은요) OpenAPI Spring Framework 7 Declarative HTTP Client 인터페이스.
 */
@HttpExchange
public interface MfdsEasyDrugApi {

	/**
	 * 의약품개요정보 목록/단건 조회 오퍼레이션 (GET /getDrbEasyDrugList).
	 */
	@GetExchange("/getDrbEasyDrugList")
	MfdsEasyDrugApiResponse getEasyDrugList(
			@RequestParam("serviceKey") String serviceKey,
			@RequestParam("pageNo") int pageNo,
			@RequestParam("numOfRows") int numOfRows,
			@RequestParam(value = "itemName", required = false) String itemName,
			@RequestParam(value = "itemSeq", required = false) String itemSeq,
			@RequestParam("type") String type
	);
}
