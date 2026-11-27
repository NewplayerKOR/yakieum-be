package com.yakieum.domain.user.controller;

import com.yakieum.domain.user.dto.SignupEmailVerificationConfirmRequest;
import com.yakieum.domain.user.dto.SignupEmailVerificationConfirmResponse;
import com.yakieum.domain.user.dto.SignupEmailVerificationRequest;
import com.yakieum.domain.user.dto.SignupEmailVerificationRequestResponse;
import com.yakieum.domain.user.service.SignupEmailVerificationService;
import com.yakieum.global.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 이메일 회원가입 사전 6자리 인증코드 발송 및 확인 엔드포인트를 제공하는 전용 컨트롤러 (API_SPEC.md 4.1.1~4.1.2절).
 */
@RestController
@RequestMapping("/api/v1/auth/signup/email-verification")
@RequiredArgsConstructor
public class SignupEmailVerificationController {

	private final SignupEmailVerificationService signupEmailVerificationService;

	/**
	 * 회원가입 6자리 이메일 인증코드 발송 (POST /api/v1/auth/signup/email-verification/request).
	 */
	@PostMapping("/request")
	public ResponseEntity<ApiResponse<SignupEmailVerificationRequestResponse>> requestVerification(
			@Valid @RequestBody SignupEmailVerificationRequest request
	) {
		SignupEmailVerificationRequestResponse response = signupEmailVerificationService.requestVerification(request);
		return ResponseEntity.ok(ApiResponse.ok("입력하신 이메일로 6자리 인증코드를 발송했습니다.", response));
	}

	/**
	 * 회원가입 6자리 이메일 인증코드 확인 및 1회용 토큰 발급 (POST /api/v1/auth/signup/email-verification/confirm).
	 */
	@PostMapping("/confirm")
	public ResponseEntity<ApiResponse<SignupEmailVerificationConfirmResponse>> confirmVerification(
			@Valid @RequestBody SignupEmailVerificationConfirmRequest request
	) {
		SignupEmailVerificationConfirmResponse response = signupEmailVerificationService.confirmVerification(request);
		return ResponseEntity.ok(ApiResponse.ok("이메일 인증이 완료되었습니다.", response));
	}
}
