package com.phillog.domain.intake.controller;

import com.phillog.domain.intake.dto.AdherenceStatisticsResponse;
import com.phillog.domain.intake.dto.IntakeInsightsResponse;
import com.phillog.domain.intake.service.IntakeStatisticsService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 프로필별 기간별 복약 순응도 통계 리포트 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 9.5절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/statistics")
@RequiredArgsConstructor
public class IntakeStatisticsController {

	private final IntakeStatisticsService intakeStatisticsService;

	/**
	 * 기간별 복약 순응도 통계 리포트 조회 (GET /api/v1/profiles/{profileId}/statistics/adherence?startDate=...&endDate=...).
	 */
	@GetMapping("/adherence")
	public ResponseEntity<ApiResponse<AdherenceStatisticsResponse>> getAdherenceStatistics(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
			@RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
	) {
		AdherenceStatisticsResponse response = intakeStatisticsService.getAdherenceStatistics(
				principal.userId(),
				profileId,
				startDate,
				endDate
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 복약 스트릭 및 취약 시간대 패턴 인사이트 조회 (GET /api/v1/profiles/{profileId}/statistics/insights?startDate=...&endDate=...).
	 */
	@GetMapping("/insights")
	public ResponseEntity<ApiResponse<IntakeInsightsResponse>> getInsights(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "startDate", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
			@RequestParam(value = "endDate", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
	) {
		IntakeInsightsResponse response = intakeStatisticsService.getInsights(
				principal.userId(),
				profileId,
				startDate,
				endDate
		);
		return ResponseEntity.ok(ApiResponse.ok("복약 스트릭 및 시간대별 패턴 인사이트를 조회했습니다.", response));
	}
}
