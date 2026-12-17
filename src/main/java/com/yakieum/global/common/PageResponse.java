package com.yakieum.global.common;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * 목록 페이징 조회 API의 응답 페이로드를 표준화한다.
 * Spring Data {@link Page} 구현체의 내부 직렬화 구조({@code pageable}, {@code sort} 등)를
 * 외부 REST 계약과 분리해 필요한 페이지 메타데이터만 안정적으로 노출한다.
 *
 * @param content       현재 페이지의 항목 목록
 * @param page          0부터 시작하는 현재 페이지 번호
 * @param size          페이지당 요청 크기
 * @param totalElements 전체 조회 대상 건수
 * @param totalPages    전체 페이지 수
 * @param hasNext       다음 페이지 존재 여부
 * @param <T>           목록 요소 타입
 */
public record PageResponse<T>(
		List<T> content,
		int page,
		int size,
		long totalElements,
		int totalPages,
		boolean hasNext
) {

	/**
	 * Spring Data {@link Page} 객체를 표준 {@link PageResponse}로 변환한다.
	 *
	 * @param pageData 변환할 Spring Data 페이지 결과
	 * @param <T>      목록 요소 타입
	 * @return 표준화된 페이지 응답 레코드
	 */
	public static <T> PageResponse<T> from(Page<T> pageData) {
		return new PageResponse<>(
				pageData.getContent(),
				pageData.getNumber(),
				pageData.getSize(),
				pageData.getTotalElements(),
				pageData.getTotalPages(),
				pageData.hasNext()
		);
	}
}
