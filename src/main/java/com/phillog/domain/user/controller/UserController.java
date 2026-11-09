package com.phillog.domain.user.controller;

import com.phillog.domain.user.dto.UserMeResponse;
import com.phillog.domain.user.dto.UserUpdateRequest;
import com.phillog.domain.user.service.UserService;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.security.CustomUserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 계정 정보 조회 및 수정 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 4.6절).
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

	private final UserService userService;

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
}
