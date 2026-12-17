package com.yakieum.domain.symptom.controller;

import com.yakieum.domain.symptom.dto.SymptomLogCreateRequest;
import com.yakieum.domain.symptom.dto.SymptomLogResponse;
import com.yakieum.domain.symptom.dto.SymptomLogUpdateRequest;
import com.yakieum.domain.symptom.service.SymptomLogService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.security.CustomUserPrincipal;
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
 * 복약 이상반응·증상 메모 CRUD 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 12.6~12.9절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/symptoms")
@RequiredArgsConstructor
public class SymptomLogController {

	private final SymptomLogService symptomLogService;

	/**
	 * EDITOR 이상 권한으로 복약 이상반응·증상 메모를 등록하고 201 Created로 응답한다 (POST /api/v1/profiles/{profileId}/symptoms).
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
	 * VIEWER 이상 권한으로 기간·약물 필터를 적용해 증상 메모 목록을 최신순 페이징 조회한다 (GET /api/v1/profiles/{profileId}/symptoms).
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
	 * EDITOR 이상 권한으로 기존 증상 메모의 전달된 필드만 부분 수정한다 (PATCH /api/v1/profiles/{profileId}/symptoms/{symptomLogId}).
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
	 * EDITOR 이상 권한으로 증상 메모를 삭제한다 (DELETE /api/v1/profiles/{profileId}/symptoms/{symptomLogId}).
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
