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
 * 이메일 기반 비밀번호 재설정 요청과 확정 엔드포인트를 제공한다 (API_SPEC.md 14.2~14.3절).
 *
 * <p>두 엔드포인트 모두 로그인 전 사용자가 호출하는 공개 엔드포인트로 동작한다.
 * Access Token이나 {@code HttpOnly} Refresh Token 쿠키를 발급하지 않으며,
 * 재설정 확정 시 기존 세션을 무효화해 새 비밀번호로 다시 로그인하도록 유도한다.
 */
@RestController
@RequestMapping("/api/v1/auth/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {

	private final PasswordResetService passwordResetService;

	/**
	 * 비밀번호 재설정 안내 메일 발송을 요청한다 ({@code POST /api/v1/auth/password-reset/request}, 공개).
	 *
	 * <p>계정 열거 공격을 방지하기 위해 미가입 이메일이나 소셜 전용 계정이 들어와도
	 * 예외를 노출하지 않고 동일한 {@code 200 OK} 안내 응답을 반환한다.
	 *
	 * @param request 비밀번호 재설정 대상 이메일을 담은 요청 DTO
	 * @return 안내 메시지와 빈 데이터({@code null})를 담은 성공 응답
	 */
	@PostMapping("/request")
	public ResponseEntity<ApiResponse<Void>> requestPasswordReset(
			@Valid @RequestBody PasswordResetRequest request
	) {
		passwordResetService.requestPasswordReset(request);
		return ResponseEntity.ok(ApiResponse.ok("입력하신 이메일로 비밀번호 재설정 안내를 발송했습니다.", null));
	}

	/**
	 * 1회용 재설정 토큰을 검증해 새 비밀번호를 확정한다 ({@code POST /api/v1/auth/password-reset/confirm}, 공개).
	 *
	 * <p>서비스 계층에서 토큰을 원자적으로 소비하고 {@code LOCAL} 계정의 비밀번호를 갱신한 뒤,
	 * 기존에 발급한 Refresh Token과 Access Token을 즉시 무효화한다.
	 *
	 * @param request 1회용 비밀번호 재설정 토큰과 새 비밀번호를 담은 요청 DTO
	 * @return 완료 메시지와 빈 데이터({@code null})를 담은 성공 응답
	 */
	@PostMapping("/confirm")
	public ResponseEntity<ApiResponse<Void>> confirmPasswordReset(
			@Valid @RequestBody PasswordResetConfirmRequest request
	) {
		passwordResetService.confirmPasswordReset(request);
		return ResponseEntity.ok(ApiResponse.ok("비밀번호가 성공적으로 재설정되었습니다.", null));
	}
}
