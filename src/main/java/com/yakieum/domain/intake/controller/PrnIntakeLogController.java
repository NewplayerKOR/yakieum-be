package com.yakieum.domain.intake.controller;

import com.yakieum.domain.intake.dto.PrnIntakeCreateRequest;
import com.yakieum.domain.intake.dto.PrnIntakeLogResponse;
import com.yakieum.domain.intake.service.PrnIntakeLogService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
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
 * 필요시 복용(PRN) 기록 생성, 기간별 조회 및 삭제 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 12.1~12.3절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/intake-logs/prn")
@RequiredArgsConstructor
public class PrnIntakeLogController {

	private final PrnIntakeLogService prnIntakeLogService;

	/**
	 * EDITOR 이상 권한으로 필요시 복용(PRN) 기록을 생성하고 {@code 201 Created}로 응답한다
	 * ({@code POST /api/v1/profiles/{profileId}/intake-logs/prn}).
	 *
	 * <p>최소 복용 간격 또는 1일 최대 복용 횟수 안전 가드에 위반되면 {@code force=true}가 아닌 한
	 * {@code 409 Conflict}({@code PRN_SAFETY_GUARD_TRIGGERED})로 생성이 차단된다.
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
	 * VIEWER 이상 권한으로 지정 기간(생략 시 오늘)의 필요시 복용(PRN) 이력을 최신순으로 조회한다
	 * ({@code GET /api/v1/profiles/{profileId}/intake-logs/prn}).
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
	 * EDITOR 이상 권한으로 필요시 복용(PRN) 기록을 삭제하고 차감했던 복용량을 약물 잔여 수량에 복원한다
	 * ({@code DELETE /api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}}).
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
