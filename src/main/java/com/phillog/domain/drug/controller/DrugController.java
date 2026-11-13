package com.phillog.domain.drug.controller;

import com.phillog.domain.drug.dto.DrugDetailResponse;
import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.common.PageResponse;
import com.phillog.global.security.CustomUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 식약처 허가정보·e약은요·DUR 하이브리드 의약품 검색 및 품목 상세 조회 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 6.1~6.2절).
 */
@RestController
@RequestMapping("/api/v1/drugs")
@RequiredArgsConstructor
public class DrugController {

	private final DrugService drugService;

	/**
	 * 식약처 제품 허가정보 + e약은요 통합 의약품 검색 (GET /api/v1/drugs/search).
	 */
	@GetMapping("/search")
	public ResponseEntity<ApiResponse<PageResponse<DrugSearchItemResponse>>> searchDrugs(
			@RequestParam("keyword") String keyword,
			@RequestParam(value = "etcOtc", defaultValue = "ALL") String etcOtc,
			@RequestParam(value = "includeCanceled", defaultValue = "false") boolean includeCanceled,
			@RequestParam(value = "page", defaultValue = "0") int page,
			@RequestParam(value = "size", defaultValue = "10") int size
	) {
		PageResponse<DrugSearchItemResponse> response = drugService.searchDrugs(
				keyword,
				etcOtc,
				includeCanceled,
				page,
				size
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 품목기준코드(itemSeq) 기반 의약품 상세 및 프로필 맞춤형 주의사항 조회 (GET /api/v1/drugs/{itemSeq}).
	 */
	@GetMapping("/{itemSeq}")
	public ResponseEntity<ApiResponse<DrugDetailResponse>> getDrugDetail(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable String itemSeq,
			@RequestParam(value = "profileId", required = false) Long profileId
	) {
		DrugDetailResponse response = drugService.getDrugDetail(
				principal.userId(),
				itemSeq,
				profileId
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}
}
