package com.yakieum.domain.intake.controller;

import com.yakieum.domain.intake.dto.DashboardTodayResponse;
import com.yakieum.domain.intake.service.DashboardService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 가족 전체 오늘 복약 대시보드 통합 조회 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 11.1절).
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

	private final DashboardService dashboardService;

	/**
	 * 인증 회원이 소유({@code OWNER})하거나 공유 수락({@code ACCEPTED})한 전체 프로필의 지정 일자
	 * (생략 시 요청자 타임존 기준 오늘) 복약 대시보드를 단일 요청으로 통합 조회한다 ({@code GET /api/v1/dashboard/today}).
	 */
	@GetMapping("/today")
	public ResponseEntity<ApiResponse<DashboardTodayResponse>> getTodayDashboard(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@RequestParam(value = "date", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
	) {
		DashboardTodayResponse response = dashboardService.getTodayDashboard(principal.userId(), date);
		return ResponseEntity.ok(ApiResponse.ok("가족 전체 오늘 복약 대시보드를 조회했습니다.", response));
	}
}
