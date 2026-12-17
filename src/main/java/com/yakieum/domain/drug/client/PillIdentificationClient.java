package com.yakieum.domain.drug.client;

import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.global.common.PageResponse;

/**
 * 식약처 낱알 식별 검색 외부 연동을 추상화하는 클라이언트 인터페이스이다(SRS.md 5.14절 기준).
 * {@code mfds.pill-identification.enabled} 설정에 따라 실연동 구현체({@link MfdsPillIdentificationClient})
 * 또는 로컬·테스트용 Mock 구현체({@link MockPillIdentificationClient})가 주입된다.
 */
public interface PillIdentificationClient {

	/**
	 * 모양, 색상, 앞면·뒷면 각인 조건으로 낱알 후보 목록을 0-based 페이지네이션으로 조회한다.
	 *
	 * @param shape 의약품 모양 검색어({@code null}·공백이면 조건에서 제외한다)
	 * @param color 의약품 색상 검색어({@code null}·공백이면 조건에서 제외한다)
	 * @param printFront 앞면 식별 각인 검색어({@code null}·공백이면 조건에서 제외한다)
	 * @param printBack 뒷면 식별 각인 검색어({@code null}·공백이면 조건에서 제외한다)
	 * @param page 0부터 시작하는 페이지 인덱스
	 * @param size 페이지당 조회 건수
	 * @return 조건에 일치하는 낱알 후보 목록과 페이징 메타데이터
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
