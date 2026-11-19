package com.phillog.domain.symptom.controller;

import com.phillog.domain.symptom.dto.SymptomLogCreateRequest;
import com.phillog.domain.symptom.dto.SymptomLogResponse;
import com.phillog.domain.symptom.dto.SymptomLogUpdateRequest;
import com.phillog.domain.symptom.service.SymptomLogService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.common.PageResponse;
import com.phillog.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 복약 이상반응·증상 메모 CRUD 엔드포인트 컨트롤러 (API_SPEC.md 12.6~12.9절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/symptoms")
@RequiredArgsConstructor
public class SymptomLogController {

	private final SymptomLogService symptomLogService;

	/**
	 * 복약 이상반응·증상 메모 등록 (POST /api/v1/profiles/{profileId}/symptoms).
	 */
	@PostMapping
	public ResponseEntity<ApiResponse<SymptomLogResponse>> createSymptomLog(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody SymptomLogCreateRequest request
	) {
		SymptomLogResponse response = symptomLogService.createSymptomLog(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("증상·이상반응 기록을 저장했습니다.", response));
	}

	/**
	 * 복약 이상반응·증상 메모 목록 조회 (GET /api/v1/profiles/{profileId}/symptoms).
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<PageResponse<SymptomLogResponse>>> getSymptomLogs(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "startDate", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
			@RequestParam(value = "endDate", required = false)
			@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
			@RequestParam(value = "medicationId", required = false) Long medicationId,
			@RequestParam(value = "page", defaultValue = "0") int page,
			@RequestParam(value = "size", defaultValue = "20") int size
	) {
		PageResponse<SymptomLogResponse> response = symptomLogService.getSymptomLogs(
				principal.userId(),
				profileId,
				startDate,
				endDate,
				medicationId,
				page,
				size
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 복약 이상반응·증상 메모 부분 수정 (PATCH /api/v1/profiles/{profileId}/symptoms/{symptomLogId}).
	 */
	@PatchMapping("/{symptomLogId}")
	public ResponseEntity<ApiResponse<SymptomLogResponse>> updateSymptomLog(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long symptomLogId,
			@Valid @RequestBody SymptomLogUpdateRequest request
	) {
		SymptomLogResponse response = symptomLogService.updateSymptomLog(
				principal.userId(),
				profileId,
				symptomLogId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("증상·이상반응 기록을 수정했습니다.", response));
	}

	/**
	 * 복약 이상반응·증상 메모 삭제 (DELETE /api/v1/profiles/{profileId}/symptoms/{symptomLogId}).
	 */
	@DeleteMapping("/{symptomLogId}")
	public ResponseEntity<ApiResponse<Void>> deleteSymptomLog(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long symptomLogId
	) {
		symptomLogService.deleteSymptomLog(principal.userId(), profileId, symptomLogId);
		return ResponseEntity.ok(ApiResponse.ok("증상·이상반응 기록을 삭제했습니다.", null));
	}
}
