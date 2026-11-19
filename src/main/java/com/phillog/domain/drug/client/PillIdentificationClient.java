package com.phillog.domain.drug.client;

import com.phillog.domain.drug.dto.PillIdentifyItemResponse;
import com.phillog.global.common.PageResponse;

/**
 * 식약처 낱알 식별 검색 외부 연동 추상화 인터페이스 (SRS.md 5.14절).
 */
public interface PillIdentificationClient {

	/**
	 * 모양, 색상, 앞면/뒷면 각인 조건으로 낱알 후보 목록을 페이지네이션 조회한다.
	 */
	PageResponse<PillIdentifyItemResponse> identify(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	);
}
