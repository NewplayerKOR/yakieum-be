package com.yakieum.domain.drug.client;

import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * 식약처 '의약품개요정보(e약은요, {@code DrbEasyDrugInfoService})' OpenAPI를 선언하는
 * Spring Framework 7 Declarative HTTP Client({@link HttpExchange}) 인터페이스이다.
 * e약은요 API는 일관된 JSON 봉투({@code header}/{@code body}/{@code items} 배열)를 반환하므로
 * {@link MfdsEasyDrugApiResponse}로 직접 역직렬화한다.
 */
@HttpExchange
public interface MfdsEasyDrugApi {

	/**
	 * 의약품개요정보 목록 또는 단건을 제품명({@code itemName})·품목기준코드({@code itemSeq})로 조회한다
	 * ({@code GET /getDrbEasyDrugList}).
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
