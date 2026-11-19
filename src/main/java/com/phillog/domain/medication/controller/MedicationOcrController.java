package com.phillog.domain.medication.controller;

import com.phillog.domain.medication.dto.PrescriptionOcrDraftResponse;
import com.phillog.domain.medication.service.MedicationOcrService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 처방전·약봉투 이미지 OCR 등록 초안 생성 엔드포인트를 제공하는 전용 컨트롤러 (API_SPEC.md 14.4절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/medications")
@RequiredArgsConstructor
public class MedicationOcrController {

	private final MedicationOcrService medicationOcrService;

	/**
	 * 처방전·약봉투 이미지 업로드 기반 OCR 약품 초안 생성 및 DUR 자동 사전 점검 (POST /api/v1/profiles/{profileId}/medications/ocr-draft).
	 */
	@PostMapping(value = "/ocr-draft", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public ResponseEntity<ApiResponse<PrescriptionOcrDraftResponse>> createOcrDraft(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@PathVariable Long profileId,
			@RequestPart(value = "file", required = false) MultipartFile file
	) {
		PrescriptionOcrDraftResponse response = medicationOcrService.createOcrDraft(
				principal.userId(),
				profileId,
				file
		);
		return ResponseEntity.ok(ApiResponse.ok("처방전·약봉투 OCR 초안을 생성했습니다.", response));
	}
}
