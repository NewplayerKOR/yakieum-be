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
 * 이메일 회원가입·로그인, OAuth2 소셜 로그인, 토큰 재발급, 로그아웃 엔드포인트를 제공한다 (API_SPEC.md 4.1~4.5절).
 *
 * <p>회원가입·로그인·소셜 로그인·토큰 재발급은 공개 엔드포인트로 동작하며, 로그아웃만 유효한
 * Access Token 인증을 요구한다. 토큰 발급·재발급 응답은 Access Token을 JSON 본문에 담아
 * 반환하고, Refresh Token은 {@link RefreshTokenCookieProvider}로 {@code HttpOnly} 쿠키
 * ({@code Set-Cookie})를 설정하거나 로그아웃 시 즉시 만료시킨다.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;
	private final RefreshTokenCookieProvider cookieProvider;

	/**
	 * 이메일 회원가입과 기본 본인(SELF) 프로필 자동 생성을 처리한다 ({@code POST /api/v1/auth/signup}, 공개).
	 *
	 * <p>유효성 검증을 통과한 요청으로 회원을 등록하고 {@code 201 Created} 응답을 반환한다.
	 * Access Token과 기본 프로필 정보는 응답 본문에 담고, Refresh Token은 {@code HttpOnly}
	 * {@code Set-Cookie} 헤더로 발급한다.
	 *
	 * @param request 이메일 회원가입 입력 DTO
	 * @return 회원 정보·기본 프로필 ID·Access Token이 담긴 응답과 Refresh Token 쿠키 헤더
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
	 * 이메일과 비밀번호 기반 로그인을 처리한다 ({@code POST /api/v1/auth/login}, 공개).
	 *
	 * <p>자격 증명 검증 후 {@code 200 OK} 응답 본문으로 Access Token과 기본 본인(SELF) 프로필 ID를
	 * 반환하고, Refresh Token은 {@code HttpOnly} {@code Set-Cookie} 헤더로 발급한다.
	 *
	 * @param request 이메일 로그인 요청 DTO
	 * @return 회원 정보·기본 프로필 ID·Access Token이 담긴 응답과 Refresh Token 쿠키 헤더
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
	 * 카카오·구글 OAuth2 인가 코드 교환 소셜 로그인을 처리한다 ({@code POST /api/v1/auth/oauth2/{provider}}, 공개).
	 *
	 * <p>경로 변수 {@code provider}에 맞는 소셜 클라이언트로 사용자 프로필을 조회하며, 미가입 회원이면
	 * 자동 가입과 기본 본인(SELF) 프로필 생성까지 함께 수행한다. Access Token과 신규 가입 여부({@code isNewUser})는
	 * {@code 200 OK} 본문으로 반환하고, Refresh Token은 {@code HttpOnly} {@code Set-Cookie} 헤더로 발급한다.
	 *
	 * @param provider OAuth2 제공자 식별자({@code kakao} 또는 {@code google}, 대소문자 무관)
	 * @param request 인가 코드와 선택적 redirect URI를 담은 요청 DTO
	 * @return 소셜 회원 정보·신규 가입 여부·Access Token이 담긴 응답과 Refresh Token 쿠키 헤더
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
	 * Refresh Token 쿠키를 검증해 새 Access Token과 회전(Rotation)된 Refresh Token을 재발급한다
	 * ({@code POST /api/v1/auth/refresh}, 공개).
	 *
	 * <p>쿠키가 누락된 요청도 스프링 프레임워크 예외 대신 서비스 계층의 {@code AUTH_REFRESH_TOKEN_EXPIRED}
	 * 비즈니스 예외로 일관되게 처리하기 위해 {@code required = false}로 쿠키를 추출한다.
	 * 검증 성공 시 새 Access Token을 {@code 200 OK} 본문으로 반환하고, 회전된 Refresh Token을
	 * {@code HttpOnly} {@code Set-Cookie} 헤더로 덮어쓴다.
	 *
	 * @param refreshToken 브라우저가 전송한 {@code refresh_token} 쿠키 값(누락 가능)
	 * @return 새 Access Token이 담긴 응답과 회전된 Refresh Token 쿠키 헤더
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
	 * 인증된 회원을 로그아웃 처리하고 발급된 세션을 폐기한다 ({@code POST /api/v1/auth/logout}, 인증 필수).
	 *
	 * <p>{@code JwtAuthenticationFilter}가 {@code Authorization} 헤더의 Bearer Access Token을 검증해
	 * 주입한 {@link CustomUserPrincipal}로 대상 회원을 식별한다. Redis의 Refresh Token 삭제와 기존
	 * Access Token 즉시 무효화를 서비스에 위임한 뒤, {@code Max-Age=0} 만료 쿠키를 {@code Set-Cookie}
	 * 헤더에 내려 브라우저의 {@code refresh_token} 쿠키를 제거한다.
	 *
	 * @param principal Access Token 검증으로 주입된 인증 주체
	 * @return 빈 데이터({@code Void}) 성공 응답과 만료 처리된 Refresh Token 쿠키 헤더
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
