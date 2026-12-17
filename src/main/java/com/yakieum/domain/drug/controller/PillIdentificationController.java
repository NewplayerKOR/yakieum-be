package com.yakieum.domain.drug.controller;

import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.domain.drug.service.PillIdentificationService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.common.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 식약처 낱알식별정보 기반 의약품 외형 검색 엔드포인트를 제공한다 (API_SPEC.md 14.1절).
 */
@RestController
@RequestMapping("/api/v1/drugs")
@RequiredArgsConstructor
public class PillIdentificationController {

	private final PillIdentificationService pillIdentificationService;

	/**
	 * 모양·색상·앞면 각인·뒷면 각인 조건으로 낱알 후보 목록을 검색한다 (GET /api/v1/drugs/identify).
	 * 네 가지 외형 조건 중 최소 1개 이상을 입력해야 한다.
	 *
	 * @param shape 제형 모양(예: 원형, 타원형)
	 * @param color 색상(앞·뒤 색상 컬럼 모두 대상)
	 * @param printFront 앞면 식별 각인 문자
	 * @param printBack 뒷면 식별 각인 문자
	 * @param page 0 기반 페이지 번호
	 * @param size 페이지 크기(1~50)
	 * @return 낱알 식별 후보 페이지 응답
	 */
	@GetMapping("/identify")
	public ResponseEntity<ApiResponse<PageResponse<PillIdentifyItemResponse>>> identifyPills(
			@RequestParam(value = "shape", required = false) String shape,
			@RequestParam(value = "color", required = false) String color,
			@RequestParam(value = "printFront", required = false) String printFront,
			@RequestParam(value = "printBack", required = false) String printBack,
			@RequestParam(value = "page", defaultValue = "0") int page,
			@RequestParam(value = "size", defaultValue = "20") int size
	) {
		PageResponse<PillIdentifyItemResponse> response = pillIdentificationService.identifyPills(
				shape,
				color,
				printFront,
				printBack,
				page,
				size
		);
		return ResponseEntity.ok(ApiResponse.ok("낱알 식별 검색을 완료했습니다.", response));
	}
}
