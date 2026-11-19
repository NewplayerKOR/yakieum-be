package com.phillog.domain.intake.controller;

import com.phillog.domain.intake.dto.PrnIntakeCreateRequest;
import com.phillog.domain.intake.dto.PrnIntakeLogResponse;
import com.phillog.domain.intake.service.PrnIntakeLogService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 필요시 복용(PRN) 기록 생성, 기간별 조회 및 삭제 엔드포인트 컨트롤러 (API_SPEC.md 12.1~12.3절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/intake-logs/prn")
@RequiredArgsConstructor
public class PrnIntakeLogController {

	private final PrnIntakeLogService prnIntakeLogService;

	/**
	 * 필요시 복용(PRN) 기록 생성 (POST /api/v1/profiles/{profileId}/intake-logs/prn).
	 */
	@PostMapping
	public ResponseEntity<ApiResponse<PrnIntakeLogResponse>> createPrnIntakeLog(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody PrnIntakeCreateRequest request
	) {
		PrnIntakeLogResponse response = prnIntakeLogService.createPrnIntakeLog(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("필요시 복용(PRN) 기록을 저장했습니다.", response));
	}

	/**
	 * 필요시 복용(PRN) 이력 조회 (GET /api/v1/profiles/{profileId}/intake-logs/prn).
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<List<PrnIntakeLogResponse>>> getPrnIntakeLogs(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "startDate", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
			@RequestParam(value = "endDate", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate
	) {
		List<PrnIntakeLogResponse> responses = prnIntakeLogService.getPrnIntakeLogs(
				principal.userId(),
				profileId,
				startDate,
				endDate
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", responses));
	}

	/**
	 * 필요시 복용(PRN) 기록 삭제 (DELETE /api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}).
	 */
	@DeleteMapping("/{prnLogId}")
	public ResponseEntity<ApiResponse<Void>> deletePrnIntakeLog(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long prnLogId
	) {
		prnIntakeLogService.deletePrnIntakeLog(principal.userId(), profileId, prnLogId);
		return ResponseEntity.ok(ApiResponse.ok("필요시 복용(PRN) 기록을 삭제했습니다.", null));
	}
}
