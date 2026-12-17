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
 * 인증된 회원의 계정 조회·수정, 비밀번호 변경, 회원탈퇴 엔드포인트를 제공한다 (API_SPEC.md 4.6~4.8절).
 *
 * <p>모든 엔드포인트는 {@code Authorization} 헤더의 Bearer Access Token 인증이 필수이며,
 * {@code JwtAuthenticationFilter}가 주입한 {@link CustomUserPrincipal}로 요청 주체를 식별한다.
 * 회원탈퇴 완료 시에는 {@link RefreshTokenCookieProvider}로 {@code HttpOnly} Refresh Token 쿠키를
 * 즉시 만료({@code Max-Age=0})시켜 클라이언트 세션까지 정리한다.
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

	private final UserService userService;
	private final RefreshTokenCookieProvider cookieProvider;

	/**
	 * 현재 인증된 회원의 계정 정보를 조회한다 ({@code GET /api/v1/users/me}, 인증 필수).
	 *
	 * @param principal Access Token 검증으로 주입된 인증 주체
	 * @return 회원 기본 정보·알림 활성화 여부·타임존을 담은 성공 응답
	 */
	@GetMapping("/me")
	public ResponseEntity<ApiResponse<UserMeResponse>> getMe(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		UserMeResponse response = userService.getMe(principal.userId());
		return ResponseEntity.ok(ApiResponse.ok("조회 성공", response));
	}

	/**
	 * 현재 인증된 회원의 이름, 전체 알림 설정, 타임존을 부분 수정한다 ({@code PATCH /api/v1/users/me}, 인증 필수).
	 *
	 * <p>요청 DTO에서 {@code null}이거나 공백인 항목은 기존 값을 유지하고 전달된 항목만 갱신한다.
	 *
	 * @param principal Access Token 검증으로 주입된 인증 주체
	 * @param request 부분 수정할 회원 정보 요청 DTO
	 * @return 수정 결과를 반영한 회원 계정 정보 응답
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
	 * {@code LOCAL} 계정의 현재 비밀번호를 검증한 뒤 새 비밀번호로 변경한다
	 * ({@code PATCH /api/v1/users/me/password}, 인증 필수).
	 *
	 * <p>소셜 로그인 계정은 변경 대상에서 제외하며, 비밀번호 변경을 완료하면 서비스 계층이
	 * 기존 Refresh Token과 Access Token 무효화 이벤트를 발행한다.
	 *
	 * @param principal Access Token 검증으로 주입된 인증 주체
	 * @param request 현재 비밀번호와 새 비밀번호를 담은 요청 DTO
	 * @return 완료 메시지와 빈 데이터({@code null})를 담은 성공 응답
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
	 * 현재 인증된 회원을 탈퇴 처리하고 관련 데이터와 세션을 정리한다 ({@code DELETE /api/v1/users/me}, 인증 필수).
	 *
	 * <p>소셜 로그인 계정은 요청 본문 없이 탈퇴할 수 있으므로 {@code @RequestBody(required = false)}로
	 * 본문을 선택 수신하며, {@code LOCAL} 계정은 서비스 계층에서 {@code currentPassword} 일치를 필수로 검증한다.
	 * 물리 삭제와 서버 측 토큰 무효화 이벤트 발행 후, {@code Max-Age=0} 만료 쿠키를 {@code Set-Cookie}
	 * 헤더로 내려 브라우저의 {@code refresh_token} 쿠키를 제거한다.
	 *
	 * @param principal Access Token 검증으로 주입된 인증 주체
	 * @param request 회원탈퇴 요청 DTO({@code LOCAL} 계정은 {@code currentPassword} 필수, 소셜 계정은 생략 가능)
	 * @return 완료 메시지와 빈 데이터({@code null})를 담은 성공 응답 및 만료 쿠키 헤더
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
