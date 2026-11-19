package com.phillog.domain.report.controller;

import com.phillog.domain.report.dto.MedicalSummaryReportResponse;
import com.phillog.domain.report.service.MedicalReportService;
import com.phillog.global.common.ApiResponse;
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
 * 병원·약국 제출용 통합 복약 요약 리포트 엔드포인트 컨트롤러 (SRS.md 5.13절 F4, API_SPEC.md 13.1절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/reports")
@RequiredArgsConstructor
public class MedicalReportController {

	private final MedicalReportService medicalReportService;

	/**
	 * 병원·약국 제출용 통합 복약 요약 리포트 조회 (GET /api/v1/profiles/{profileId}/reports/medical-summary?days=30).
	 */
	@GetMapping("/medical-summary")
	public ResponseEntity<ApiResponse<MedicalSummaryReportResponse>> getMedicalSummary(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "days", defaultValue = "30") int days
	) {
		MedicalSummaryReportResponse response = medicalReportService.getMedicalSummary(
				principal.userId(),
				profileId,
				days
		);
		return ResponseEntity.ok(ApiResponse.ok("병원·약국 제출용 복약 요약 리포트를 조회했습니다.", response));
	}
}
