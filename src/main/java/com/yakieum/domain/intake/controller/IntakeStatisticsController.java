package com.yakieum.domain.intake.controller;

import com.yakieum.domain.intake.dto.AdherenceStatisticsResponse;
import com.yakieum.domain.intake.dto.IntakeInsightsResponse;
import com.yakieum.domain.intake.service.IntakeStatisticsService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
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
 * 프로필별 기간별 복약 순응도 통계 리포트와 스트릭·취약 시간대 패턴 인사이트 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 9.5, 13.2절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/statistics")
@RequiredArgsConstructor
public class IntakeStatisticsController {

	private final IntakeStatisticsService intakeStatisticsService;

	/**
	 * VIEWER 이상 권한으로 지정 기간의 전체 및 약물별 복약 순응도 통계 리포트를 조회한다
	 * ({@code GET /api/v1/profiles/{profileId}/statistics/adherence?startDate=...&endDate=...}).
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
	 * VIEWER 이상 권한으로 지정 기간(생략 시 최근 30일, 최대 365일)의 연속 복약 달성일(Streak)과
	 * 취약 시간대 패턴 인사이트를 조회한다 ({@code GET /api/v1/profiles/{profileId}/statistics/insights?startDate=...&endDate=...}).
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
