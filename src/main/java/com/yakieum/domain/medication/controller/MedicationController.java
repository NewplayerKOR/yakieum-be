package com.yakieum.domain.medication.controller;

import com.yakieum.domain.medication.dto.MedicationCreateRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckResponse;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.dto.MedicationUpdateRequest;
import com.yakieum.domain.medication.service.MedicationService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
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
 * 프로필별 복용 약물(Medication) CRUD, 그룹 목록, 잔여 수량 관리 및 일괄 DUR 사전 점검 엔드포인트를 제공하는 컨트롤러이다 (API_SPEC.md 7.1~7.4절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/medications")
@RequiredArgsConstructor
public class MedicationController {

	private final MedicationService medicationService;

	/**
	 * VIEWER 이상 권한으로 다건 약물 등록 전 DUR·병용금기·효능군중복을 일괄 사전 점검한다 (POST /api/v1/profiles/{profileId}/medications/dur-check).
	 */
	@PostMapping("/dur-check")
	public ResponseEntity<ApiResponse<MedicationDurCheckResponse>> checkDurSafety(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody MedicationDurCheckRequest request
	) {
		MedicationDurCheckResponse response = medicationService.checkDurSafety(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("DUR 사전 안전 점검이 완료되었습니다.", response));
	}

	/**
	 * EDITOR 이상 권한으로 복용 약물을 등록하고 201 Created로 응답한다 (POST /api/v1/profiles/{profileId}/medications).
	 */
	@PostMapping
	public ResponseEntity<ApiResponse<MedicationResponse>> createMedication(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@Valid @RequestBody MedicationCreateRequest request
	) {
		MedicationResponse response = medicationService.createMedication(
				principal.userId(),
				profileId,
				request
		);
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(ApiResponse.ok("복용 약물이 등록되었습니다.", response));
	}

	/**
	 * VIEWER 이상 권한으로 프로필별 복용 약물 목록을 활성 여부·그룹명 필터와 함께 조회한다 (GET /api/v1/profiles/{profileId}/medications).
	 */
	@GetMapping
	public ResponseEntity<ApiResponse<List<MedicationResponse>>> getMedications(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "activeOnly", defaultValue = "true") boolean activeOnly,
			@RequestParam(value = "groupName", required = false) String groupName
	) {
		List<MedicationResponse> responses = medicationService.getMedications(
				principal.userId(),
				profileId,
				activeOnly,
				groupName
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", responses));
	}

	/**
	 * VIEWER 이상 권한으로 프로필별 약물 고유 그룹명 목록을 조회한다 (GET /api/v1/profiles/{profileId}/medications/groups).
	 */
	@GetMapping("/groups")
	public ResponseEntity<ApiResponse<List<String>>> getMedicationGroups(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestParam(value = "activeOnly", defaultValue = "true") boolean activeOnly
	) {
		List<String> groups = medicationService.getMedicationGroups(
				principal.userId(),
				profileId,
				activeOnly
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", groups));
	}

	/**
	 * VIEWER 이상 권한으로 복용 약물 상세 정보와 DUR 경고·소진 예측을 조회한다 (GET /api/v1/profiles/{profileId}/medications/{medicationId}).
	 */
	@GetMapping("/{medicationId}")
	public ResponseEntity<ApiResponse<MedicationResponse>> getMedicationDetail(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long medicationId
	) {
		MedicationResponse response = medicationService.getMedicationDetail(
				principal.userId(),
				profileId,
				medicationId
		);
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * EDITOR 이상 권한으로 복용 약물 정보를 부분 수정한다 (PATCH /api/v1/profiles/{profileId}/medications/{medicationId}).
	 */
	@PatchMapping("/{medicationId}")
	public ResponseEntity<ApiResponse<MedicationResponse>> updateMedication(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long medicationId,
			@Valid @RequestBody MedicationUpdateRequest request
	) {
		MedicationResponse response = medicationService.updateMedication(
				principal.userId(),
				profileId,
				medicationId,
				request
		);
		return ResponseEntity.ok(ApiResponse.ok("복용 약물 정보가 수정되었습니다.", response));
	}

	/**
	 * EDITOR 이상 권한으로 복용 약물과 연결된 스케줄을 비활성화(Soft Delete)한다 (DELETE /api/v1/profiles/{profileId}/medications/{medicationId}).
	 */
	@DeleteMapping("/{medicationId}")
	public ResponseEntity<ApiResponse<Void>> deactivateMedication(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@PathVariable Long medicationId
	) {
		medicationService.deactivateMedication(
				principal.userId(),
				profileId,
				medicationId
		);
		return ResponseEntity.ok(ApiResponse.ok("복용 약물이 비활성화되었습니다.", null));
	}
}
