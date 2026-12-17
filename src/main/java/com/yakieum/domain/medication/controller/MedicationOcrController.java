package com.yakieum.domain.medication.controller;

import com.yakieum.domain.medication.dto.PrescriptionOcrDraftResponse;
import com.yakieum.domain.medication.service.MedicationOcrService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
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
 * 처방전·약봉투 이미지 OCR 등록 초안 생성 엔드포인트를 제공하는 전용 컨트롤러이다 (API_SPEC.md 14.4절).
 */
@RestController
@RequestMapping("/api/v1/profiles/{profileId}/medications")
@RequiredArgsConstructor
public class MedicationOcrController {

	private final MedicationOcrService medicationOcrService;

	/**
	 * EDITOR 이상 권한으로 처방전·약봉투 Multipart 이미지를 메모리에서 OCR 분석하고
	 * 식약처 매칭 및 자동 DUR 사전 점검 초안을 생성한다 (POST /api/v1/profiles/{profileId}/medications/ocr-draft).
	 *
	 * <p>{@code file} 파트를 {@code required = false}로 수용해 파일 누락 시에도 서비스 검증을 거쳐
	 * 일관된 도메인 오류 코드({@code OCR_INVALID_IMAGE})를 반환한다.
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
