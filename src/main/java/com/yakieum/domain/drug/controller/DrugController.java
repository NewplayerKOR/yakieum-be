package com.yakieum.domain.drug.controller;

import com.yakieum.domain.drug.dto.DrugDetailResponse;
import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 식약처 허가정보·e약은요·DUR 기반 하이브리드 의약품 검색과 품목 상세 조회 엔드포인트를 제공한다 (API_SPEC.md 6.1~6.2절).
 */
@RestController
@RequestMapping("/api/v1/drugs")
@RequiredArgsConstructor
public class DrugController {

	private final DrugService drugService;

	/**
	 * 식약처 제품 허가정보와 e약은요 로컬 캐시를 결합해 의약품을 검색한다 (GET /api/v1/drugs/search).
	 *
	 * @param keyword 제품명 검색어(공백 제외 최소 2자 이상)
	 * @param etcOtc 전문·일반의약품 구분 필터({@code ALL}, {@code ETC}, {@code OTC})
	 * @param includeCanceled 허가취소 품목 포함 여부
	 * @param page 0 기반 페이지 번호
	 * @param size 페이지 크기(1~50 범위, 범위 외 값은 기본값 10 적용)
	 * @return 검색 결과 페이지 응답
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
	 * 품목기준코드(itemSeq)로 의약품 상세 정보와 DUR 요약을 조회한다 (GET /api/v1/drugs/{itemSeq}).
	 * {@code profileId}를 함께 전달하면 해당 프로필의 접근 권한을 검증한 뒤 맞춤형 안전 경고를 산출해 포함한다.
	 *
	 * @param principal 인증된 사용자 주체
	 * @param itemSeq 식약처 품목기준코드
	 * @param profileId 맞춤형 경고 평가 대상 프로필 ID(미전달 시 경고 목록을 비워 반환)
	 * @return 의약품 상세·DUR 요약·맞춤형 경고 응답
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
