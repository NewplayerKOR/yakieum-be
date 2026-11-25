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
 * 식약처 낱알 식별 검색 엔드포인트를 제공하는 전용 컨트롤러 (API_SPEC.md 14.1절).
 */
@RestController
@RequestMapping("/api/v1/drugs")
@RequiredArgsConstructor
public class PillIdentificationController {

	private final PillIdentificationService pillIdentificationService;

	/**
	 * 모양·색상·각인 기반 낱알 식별 검색 (GET /api/v1/drugs/identify).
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
