package com.yakieum.domain.user.controller;

import com.yakieum.domain.user.dto.PasswordResetConfirmRequest;
import com.yakieum.domain.user.dto.PasswordResetRequest;
import com.yakieum.domain.user.service.PasswordResetService;
import com.yakieum.global.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 이메일 기반 비밀번호 재설정 요청 및 확정 엔드포인트를 제공하는 전용 컨트롤러 (API_SPEC.md 14.2~14.3절).
 */
@RestController
@RequestMapping("/api/v1/auth/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {

	private final PasswordResetService passwordResetService;

	/**
	 * 이메일 비밀번호 재설정 요청 (POST /api/v1/auth/password-reset/request).
	 */
	@PostMapping("/request")
	public ResponseEntity<ApiResponse<Void>> requestPasswordReset(
			@Valid @RequestBody PasswordResetRequest request
	) {
		passwordResetService.requestPasswordReset(request);
		return ResponseEntity.ok(ApiResponse.ok("입력하신 이메일로 비밀번호 재설정 안내를 발송했습니다.", null));
	}

	/**
	 * 이메일 비밀번호 재설정 확정 (POST /api/v1/auth/password-reset/confirm).
	 */
	@PostMapping("/confirm")
	public ResponseEntity<ApiResponse<Void>> confirmPasswordReset(
			@Valid @RequestBody PasswordResetConfirmRequest request
	) {
		passwordResetService.confirmPasswordReset(request);
		return ResponseEntity.ok(ApiResponse.ok("비밀번호가 성공적으로 재설정되었습니다.", null));
	}
}
