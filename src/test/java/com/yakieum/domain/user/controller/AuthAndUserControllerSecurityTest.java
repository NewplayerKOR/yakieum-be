package com.yakieum.domain.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.user.dto.AuthTokenResponse;
import com.yakieum.domain.user.dto.LoginRequest;
import com.yakieum.domain.user.dto.OAuth2LoginRequest;
import com.yakieum.domain.user.dto.OAuth2LoginResponse;
import com.yakieum.domain.user.dto.SignupRequest;
import com.yakieum.domain.user.dto.TokenRefreshResponse;
import com.yakieum.domain.user.dto.UserMeResponse;
import com.yakieum.domain.user.dto.UserPasswordChangeRequest;
import com.yakieum.domain.user.dto.UserUpdateRequest;
import com.yakieum.domain.user.dto.UserWithdrawRequest;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.service.AuthService;
import com.yakieum.domain.user.service.AuthService.AuthResult;
import com.yakieum.domain.user.service.AuthService.OAuth2AuthResult;
import com.yakieum.domain.user.service.AuthService.RefreshResult;
import com.yakieum.domain.user.service.UserService;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.error.GlobalExceptionHandler;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RefreshTokenCookieProvider;
import jakarta.servlet.http.Cookie;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * AuthController, UserController 및 Spring Security JWT 필터 체인 통합 슬라이스 테스트.
 */
@WebMvcTest(controllers = {AuthController.class, UserController.class})
@Import({
		SecurityConfig.class,
		JwtAuthenticationFilter.class,
		JwtAuthenticationEntryPoint.class,
		JwtAccessDeniedHandler.class,
		JwtTokenProvider.class,
		RefreshTokenCookieProvider.class,
		GlobalExceptionHandler.class
})
@ActiveProfiles("test")
class AuthAndUserControllerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@MockitoBean
	private AuthService authService;

	@MockitoBean
	private UserService userService;

	@Test
	@DisplayName("POST /api/v1/auth/signup 호출 시 201 Created, refresh_token HttpOnly 쿠키, 표준 응답을 반환한다")
	void signupReturns201AndSetsRefreshCookie() throws Exception {
		AuthTokenResponse tokenResponse = new AuthTokenResponse(
				1L,
				"user@phillog.com",
				"홍길동",
				10L,
				"sample-access-token",
				3600L
		);
		when(authService.signup(any(SignupRequest.class)))
				.thenReturn(new AuthResult(tokenResponse, "sample-refresh-token"));

		String requestJson = """
				{
				  "email": "user@phillog.com",
				  "password": "Password123!",
				  "name": "홍길동",
				  "birthDate": "1990-05-15",
				  "gender": "MALE"
				}
				""";

		MvcResult mvcResult = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isCreated())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.code").value("SUCCESS"))
				.andExpect(jsonPath("$.data.userId").value(1))
				.andExpect(jsonPath("$.data.defaultProfileId").value(10))
				.andExpect(jsonPath("$.data.accessToken").value("sample-access-token"))
				.andExpect(jsonPath("$.data.accessTokenExpiresIn").value(3600))
				.andReturn();

		String setCookie = mvcResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(setCookie)
				.contains("refresh_token=sample-refresh-token")
				.contains("Path=/api/v1/auth")
				.contains("Max-Age=1209600")
				.contains("HttpOnly")
				.contains("SameSite=Lax");
	}

	@Test
	@DisplayName("POST /api/v1/auth/login 호출 시 200 OK와 refresh_token 쿠키 및 토큰 정보를 반환한다")
	void loginReturns200AndSetsRefreshCookie() throws Exception {
		AuthTokenResponse tokenResponse = new AuthTokenResponse(
				1L,
				"user@phillog.com",
				"홍길동",
				10L,
				"login-access-token",
				3600L
		);
		when(authService.login(any(LoginRequest.class)))
				.thenReturn(new AuthResult(tokenResponse, "login-refresh-token"));

		String requestJson = """
				{
				  "email": "user@phillog.com",
				  "password": "Password123!"
				}
				""";

		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.accessToken").value("login-access-token"));
	}

	@Test
	@DisplayName("POST /api/v1/auth/oauth2/{provider} 호출 시 200 OK와 소셜 로그인 응답 및 refresh_token 쿠키를 반환한다")
	void oauth2LoginReturns200AndSetsRefreshCookie() throws Exception {
		OAuth2LoginResponse oauth2Response = new OAuth2LoginResponse(
				2L,
				"kakao_user@kakao.com",
				"김보호",
				AuthProvider.KAKAO,
				true,
				11L,
				"kakao-jwt-access-token",
				3600L
		);
		when(authService.oauth2Login(eq("kakao"), any(OAuth2LoginRequest.class)))
				.thenReturn(new OAuth2AuthResult(oauth2Response, "kakao-jwt-refresh-token"));

		String requestJson = """
				{
				  "authorizationCode": "4/0AfJohXl...",
				  "redirectUri": "http://localhost:3000/auth/callback/kakao"
				}
				""";

		MvcResult mvcResult = mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content(requestJson))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("소셜 로그인이 완료되었습니다."))
				.andExpect(jsonPath("$.data.userId").value(2))
				.andExpect(jsonPath("$.data.email").value("kakao_user@kakao.com"))
				.andExpect(jsonPath("$.data.authProvider").value("KAKAO"))
				.andExpect(jsonPath("$.data.isNewUser").value(true))
				.andExpect(jsonPath("$.data.defaultProfileId").value(11))
				.andExpect(jsonPath("$.data.accessToken").value("kakao-jwt-access-token"))
				.andReturn();

		assertThat(mvcResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
				.contains("refresh_token=kakao-jwt-refresh-token")
				.contains("HttpOnly");
	}

	@Test
	@DisplayName("POST /api/v1/auth/oauth2/{provider} 호출 시 인가 코드 교환에 실패하면 400 AUTH_OAUTH2_EXCHANGE_FAILED를 반환한다")
	void oauth2LoginExchangeFailedReturns400() throws Exception {
		when(authService.oauth2Login(eq("google"), any(OAuth2LoginRequest.class)))
				.thenThrow(new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED));

		mockMvc.perform(post("/api/v1/auth/oauth2/google")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "expired-auth-code"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED.getCode()));
	}

	@Test
	@DisplayName("POST /api/v1/auth/refresh 호출 시 refresh_token 쿠키로 회전된 새 토큰과 쿠키를 반환한다")
	void refreshRotatesTokenAndCookie() throws Exception {
		TokenRefreshResponse refreshResponse = new TokenRefreshResponse("rotated-access-token", 3600L);
		when(authService.refresh("old-refresh-token"))
				.thenReturn(new RefreshResult(refreshResponse, "rotated-refresh-token"));

		MvcResult mvcResult = mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(new Cookie("refresh_token", "old-refresh-token")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.accessToken").value("rotated-access-token"))
				.andExpect(jsonPath("$.data.accessTokenExpiresIn").value(3600))
				.andReturn();

		String setCookie = mvcResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(setCookie).contains("refresh_token=rotated-refresh-token");
	}

	@Test
	@DisplayName("POST /api/v1/auth/refresh 호출 시 쿠키가 누락되면 401 AUTH_REFRESH_TOKEN_EXPIRED를 반환한다")
	void refreshWithoutCookieReturns401() throws Exception {
		when(authService.refresh(null))
				.thenThrow(new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED));

		mockMvc.perform(post("/api/v1/auth/refresh"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));
	}

	@Test
	@DisplayName("미인증 상태로 보호된 엔드포인트 호출 시 JwtAuthenticationEntryPoint가 401 AUTH_UNAUTHORIZED를 반환한다")
	void unauthenticatedRequestReturns401Json() throws Exception {
		mockMvc.perform(get("/api/v1/users/me"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()))
				.andExpect(jsonPath("$.message").value(ErrorCode.AUTH_UNAUTHORIZED.getMessage()));
	}

	@Test
	@DisplayName("유효한 Bearer Access Token으로 GET/PATCH /api/v1/users/me 및 POST /api/v1/auth/logout을 수행한다")
	void authenticatedRequestsSucceed() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		UserMeResponse meResponse = new UserMeResponse(
				1L,
				"user@phillog.com",
				"홍길동",
				AuthProvider.LOCAL,
				true,
				"Asia/Seoul",
				OffsetDateTime.now()
		);
		when(userService.getMe(1L)).thenReturn(meResponse);

		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.userId").value(1))
				.andExpect(jsonPath("$.data.email").value("user@phillog.com"));

		UserMeResponse updatedResponse = new UserMeResponse(
				1L,
				"user@phillog.com",
				"홍길동(보호자)",
				AuthProvider.LOCAL,
				false,
				"Asia/Seoul",
				OffsetDateTime.now()
		);
		when(userService.updateMe(eq(1L), any(UserUpdateRequest.class))).thenReturn(updatedResponse);

		mockMvc.perform(patch("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "홍길동(보호자)",
								  "pushEnabled": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.name").value("홍길동(보호자)"))
				.andExpect(jsonPath("$.data.pushEnabled").value(false));

		MvcResult logoutResult = mockMvc.perform(post("/api/v1/auth/logout")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andReturn();

		verify(authService).logout(1L);
		assertThat(logoutResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
				.contains("refresh_token=")
				.contains("Max-Age=0");
	}

	@Test
	@DisplayName("PATCH /api/v1/users/me/password 및 DELETE /api/v1/users/me 호출 시 비밀번호 변경, 회원탈퇴 쿠키 만료 및 에러 응답을 반환한다")
	void changePasswordAndWithdrawMeEndpoints() throws Exception {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@phillog.com");

		// 1. 비밀번호 변경 성공 (200 OK, data: null)
		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "CurrentPassword123!",
								  "newPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data").doesNotExist());

		verify(userService).changePassword(
				eq(1L),
				eq(new UserPasswordChangeRequest("CurrentPassword123!", "NewPassword456!"))
		);

		// 2. 새 비밀번호 8자 미만 시 400 COMMON_INVALID_INPUT
		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "CurrentPassword123!",
								  "newPassword": "short"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 3. 소셜 계정 비밀번호 변경 시도 시 400 USER_PASSWORD_CHANGE_NOT_ALLOWED
		doThrow(new BusinessException(ErrorCode.USER_PASSWORD_CHANGE_NOT_ALLOWED))
				.when(userService).changePassword(eq(2L), any(UserPasswordChangeRequest.class));
		String socialToken = jwtTokenProvider.createAccessToken(2L, "kakao@phillog.com");

		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "AnyPassword123!",
								  "newPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_CHANGE_NOT_ALLOWED.getCode()));

		// 4. 회원탈퇴 성공 (LOCAL 바디 포함 & 소셜 바디 생략 모두 200 OK 및 refresh_token Max-Age=0 쿠키 만료)
		MvcResult withdrawResult = mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data").doesNotExist())
				.andReturn();

		verify(userService).withdrawMe(eq(1L), eq(new UserWithdrawRequest("NewPassword456!")));
		assertThat(withdrawResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
				.contains("refresh_token=")
				.contains("Max-Age=0");

		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE));
	}
}
