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
 * 이메일 회원가입 사전 6자리 인증코드 발송과 확인 엔드포인트를 제공한다 (API_SPEC.md 4.1.1~4.1.2절).
 *
 * <p>두 엔드포인트 모두 회원가입 이전 단계에서 호출하는 공개 엔드포인트로 동작한다.
 * JWT Access Token이나 {@code HttpOnly} Refresh Token 쿠키는 발급하지 않으며,
 * 인증코드 확인에 성공하면 회원가입 요청({@code POST /api/v1/auth/signup})에 전달할
 * 1회용 이메일 선인증 토큰을 응답 본문으로 반환한다.
 */
@RestController
@RequestMapping("/api/v1/auth/signup/email-verification")
@RequiredArgsConstructor
public class SignupEmailVerificationController {

	private final SignupEmailVerificationService signupEmailVerificationService;

	/**
	 * 회원가입 사전 인증용 6자리 이메일 인증코드 발송을 요청한다
	 * ({@code POST /api/v1/auth/signup/email-verification/request}, 공개).
	 *
	 * <p>미가입 이메일 여부, 재발송 쿨다운, 일일 발송 상한을 검증한 뒤 인증코드 메일을 발송하고,
	 * 클라이언트가 만료·재발송 타이머를 표시할 수 있도록 유효 시간과 쿨다운 정보를 함께 반환한다.
	 *
	 * @param request 인증코드를 수신할 이메일을 담은 요청 DTO
	 * @return 정규화된 이메일, 인증코드 유효 시간(초), 재발송 쿨다운(초)을 담은 성공 응답
	 */
	@PostMapping("/request")
	public ResponseEntity<ApiResponse<SignupEmailVerificationRequestResponse>> requestVerification(
			@Valid @RequestBody SignupEmailVerificationRequest request
	) {
		SignupEmailVerificationRequestResponse response = signupEmailVerificationService.requestVerification(request);
		return ResponseEntity.ok(ApiResponse.ok("입력하신 이메일로 6자리 인증코드를 발송했습니다.", response));
	}

	/**
	 * 사용자가 입력한 6자리 이메일 인증코드를 검증하고 1회용 회원가입 인증 토큰을 발급한다
	 * ({@code POST /api/v1/auth/signup/email-verification/confirm}, 공개).
	 *
	 * <p>발급한 1회용 토큰은 유효 시간 내에 {@code POST /api/v1/auth/signup}의
	 * {@code emailVerificationToken} 필드로 전달해 소비한다.
	 *
	 * @param request 이메일과 6자리 숫자 인증코드를 담은 요청 DTO
	 * @return 정규화된 이메일, 1회용 인증 토큰, 토큰 유효 시간(초)을 담은 성공 응답
	 */
	@PostMapping("/confirm")
	public ResponseEntity<ApiResponse<SignupEmailVerificationConfirmResponse>> confirmVerification(
			@Valid @RequestBody SignupEmailVerificationConfirmRequest request
	) {
		SignupEmailVerificationConfirmResponse response = signupEmailVerificationService.confirmVerification(request);
		return ResponseEntity.ok(ApiResponse.ok("이메일 인증이 완료되었습니다.", response));
	}
}
