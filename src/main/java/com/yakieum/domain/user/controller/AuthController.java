package com.yakieum.domain.user.controller;

import com.yakieum.domain.user.dto.AuthTokenResponse;
import com.yakieum.domain.user.dto.LoginRequest;
import com.yakieum.domain.user.dto.OAuth2LoginRequest;
import com.yakieum.domain.user.dto.OAuth2LoginResponse;
import com.yakieum.domain.user.dto.SignupRequest;
import com.yakieum.domain.user.dto.TokenRefreshResponse;
import com.yakieum.domain.user.service.AuthService;
import com.yakieum.domain.user.service.AuthService.AuthResult;
import com.yakieum.domain.user.service.AuthService.OAuth2AuthResult;
import com.yakieum.domain.user.service.AuthService.RefreshResult;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.CustomUserPrincipal;
import com.yakieum.global.security.RefreshTokenCookieProvider;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 이메일 회원가입, 로그인, OAuth2 소셜 로그인, 토큰 재발급, 로그아웃 엔드포인트를 제공하는 컨트롤러 (API_SPEC.md 4.1~4.5절).
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;
	private final RefreshTokenCookieProvider cookieProvider;

	/**
	 * 이메일 회원가입 및 기본 SELF 프로필 자동 생성 (POST /api/v1/auth/signup).
	 */
	@PostMapping("/signup")
	public ResponseEntity<ApiResponse<AuthTokenResponse>> signup(
			@Valid @RequestBody SignupRequest request
	) {
		AuthResult result = authService.signup(request);
		ResponseCookie refreshCookie = cookieProvider.createCookie(result.refreshToken());

		return ResponseEntity.status(HttpStatus.CREATED)
				.header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
				.body(ApiResponse.ok("회원가입이 완료되었습니다.", result.response()));
	}

	/**
	 * 이메일 로그인 (POST /api/v1/auth/login).
	 */
	@PostMapping("/login")
	public ResponseEntity<ApiResponse<AuthTokenResponse>> login(
			@Valid @RequestBody LoginRequest request
	) {
		AuthResult result = authService.login(request);
		ResponseCookie refreshCookie = cookieProvider.createCookie(result.refreshToken());

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
				.body(ApiResponse.ok("로그인이 완료되었습니다.", result.response()));
	}

	/**
	 * 카카오/구글 OAuth2 인가 코드 교환 소셜 로그인 (POST /api/v1/auth/oauth2/{provider}).
	 */
	@PostMapping("/oauth2/{provider}")
	public ResponseEntity<ApiResponse<OAuth2LoginResponse>> oauth2Login(
			@PathVariable("provider") String provider,
			@Valid @RequestBody OAuth2LoginRequest request
	) {
		OAuth2AuthResult result = authService.oauth2Login(provider, request);
		ResponseCookie refreshCookie = cookieProvider.createCookie(result.refreshToken());

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, refreshCookie.toString())
				.body(ApiResponse.ok("소셜 로그인이 완료되었습니다.", result.response()));
	}

	/**
	 * Refresh Token 쿠키 기반 Access/Refresh 토큰 재발급 (POST /api/v1/auth/refresh).
	 */
	@PostMapping("/refresh")
	public ResponseEntity<ApiResponse<TokenRefreshResponse>> refresh(
			@CookieValue(name = RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME, required = false)
			String refreshToken
	) {
		RefreshResult result = authService.refresh(refreshToken);
		ResponseCookie rotatedCookie = cookieProvider.createCookie(result.refreshToken());

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, rotatedCookie.toString())
				.body(ApiResponse.ok("토큰이 재발급되었습니다.", result.response()));
	}

	/**
	 * 로그아웃 및 Refresh Token 폐기 (POST /api/v1/auth/logout).
	 */
	@PostMapping("/logout")
	public ResponseEntity<ApiResponse<Void>> logout(
			@AuthenticationPrincipal CustomUserPrincipal principal
	) {
		authService.logout(principal.userId());
		ResponseCookie expiredCookie = cookieProvider.createExpiredCookie();

		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, expiredCookie.toString())
				.body(ApiResponse.ok());
	}
}
