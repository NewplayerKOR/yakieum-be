package com.yakieum.domain.medication.controller;

import com.yakieum.domain.medication.dto.MedicationRefillLogResponse;
import com.yakieum.domain.medication.dto.MedicationRefillRequest;
import com.yakieum.domain.medication.service.MedicationRefillService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 약물 재처방·리필 등록 및 리필 이력 조회 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 12.4~12.5절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/medications/{medicationId}")
@RequiredArgsConstructor
public class MedicationRefillController {

	private final MedicationRefillService medicationRefillService;

	/**
	 * EDITOR 이상 권한으로 약물 재처방·리필 수량을 가산·기록하고 201 Created로 응답한다 (POST /api/v1/profiles/{profileId}/medications/{medicationId}/refill).
	 */
	@PostMapping("/refill")
	public ResponseEntity<ApiResponse<MedicationRefillLogResponse>> refillMedication(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long medicationId,
			@Valid @RequestBody MedicationRefillRequest request
	) {
		MedicationRefillLogResponse response = medicationRefillService.refillMedication(
				principal.userId(),
				profileId,
				medicationId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("약물 리필이 등록되었습니다.", response));
	}

	/**
	 * VIEWER 이상 권한으로 특정 약물의 리필 감사 이력을 최신순으로 조회한다 (GET /api/v1/profiles/{profileId}/medications/{medicationId}/refills).
	 */
	@GetMapping("/refills")
	public ResponseEntity<ApiResponse<List<MedicationRefillLogResponse>>> getRefillLogs(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long medicationId
	) {
		List<MedicationRefillLogResponse> responses = medicationRefillService.getRefillLogs(
				principal.userId(),
				profileId,
				medicationId
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", responses));
	}
}
