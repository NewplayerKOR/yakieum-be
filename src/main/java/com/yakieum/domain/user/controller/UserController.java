package com.yakieum.domain.user.controller;

import com.yakieum.domain.user.dto.UserMeResponse;
import com.yakieum.domain.user.dto.UserPasswordChangeRequest;
import com.yakieum.domain.user.dto.UserUpdateRequest;
import com.yakieum.domain.user.dto.UserWithdrawRequest;
import com.yakieum.domain.user.service.UserService;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import com.yakieum.global.security.RefreshTokenCookieProvider;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 계정 정보 조회·수정, 비밀번호 변경 및 회원탈퇴 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 4.6~4.8절).
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

	private final UserService userService;
	private final RefreshTokenCookieProvider cookieProvider;

	/**
	 * 내 계정 정보 조회 (GET /api/v1/users/me).
	 */
	@GetMapping("/me")
	public ResponseEntity<ApiResponse<UserMeResponse>> getMe(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		UserMeResponse response = userService.getMe(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 내 계정 정보 및 전체 알림 설정 수정 (PATCH /api/v1/users/me).
	 */
	@PatchMapping("/me")
	public ResponseEntity<ApiResponse<UserMeResponse>> updateMe(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@Valid @RequestBody UserUpdateRequest request
	) {
		UserMeResponse response = userService.updateMe(principal.userId(), request);
		return ResponseEntity.ok(ApiResponse.ok(response));
	}

	/**
	 * LOCAL 계정 비밀번호 변경 (PATCH /api/v1/users/me/password).
	 */
	@PatchMapping("/me/password")
	public ResponseEntity<ApiResponse<Void>> changePassword(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@Valid @RequestBody UserPasswordChangeRequest request
	) {
		userService.changePassword(principal.userId(), request);
		return ResponseEntity.ok(ApiResponse.ok("비밀번호가 변경되었습니다.", null));
	}

	/**
	 * 회원탈퇴 및 세션·데이터 물리 삭제 (DELETE /api/v1/users/me).
	 */
	@DeleteMapping("/me")
	public ResponseEntity<ApiResponse<Void>> withdrawMe(
			@AuthenticationPrincipal CustomUserPrincipal principal,
			@RequestBody(required = false) UserWithdrawRequest request
	) {
		userService.withdrawMe(principal.userId(), request);
		ResponseCookie expiredCookie = cookieProvider.createExpiredCookie();

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
				.body(ApiResponse.ok("회원탈퇴가 완료되었습니다.", null));
	}
}
