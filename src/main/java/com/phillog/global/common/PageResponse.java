package com.phillog.global.common;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * 목록 페이징 조회 API의 응답 데이터를 표준화하는 페이지네이션 래퍼.
 *
 * @param <T> 목록 요소 타입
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
	 * Spring Data Page 객체를 PageResponse로 변환한다.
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
