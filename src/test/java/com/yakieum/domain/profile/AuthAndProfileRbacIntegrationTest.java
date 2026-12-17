package com.yakieum.domain.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.client.GoogleOAuth2Client;
import com.yakieum.domain.user.client.KakaoOAuth2Client;
import com.yakieum.domain.user.client.OAuth2UserProfile;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.CustomUserPrincipal;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RefreshTokenCookieProvider;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P02-QA-01 및 TASK-P08-DEV-01 인증(JWT·Refresh Token 회전·OAuth2)과
 * 다중 프로필·공유 권한(RBAC), 비밀번호 변경 및 회원탈퇴(Hard Delete·FK 정리) 전 과정을 검증하는 통합 테스트 클래스이다.
 */
// 약물·스케줄 쓰기 경로의 공통 RBAC 가드(ProfileAccessValidator.validateEditorOrAbove)를 독립 검증하기 위해 테스트 전용 프로브 컨트롤러를 등록한다.
@SpringBootTest
@ActiveProfiles("test")
@Import(AuthAndProfileRbacIntegrationTest.RbacGuardProbeConfig.class)
class AuthAndProfileRbacIntegrationTest {

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	// 외부 Redis와 카카오·구글 OAuth2 인증 서버 의존성을 격리하고, Refresh Token 저장·회전·폐기를 인메모리 맵으로 재현한다.
	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private KakaoOAuth2Client kakaoOAuth2Client;

	@MockitoBean
	private GoogleOAuth2Client googleOAuth2Client;

	private final Map<Long, String> inMemoryRefreshTokenStore = new ConcurrentHashMap<>();
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext)
				.apply(springSecurity())
				.defaultResponseCharacterEncoding(StandardCharsets.UTF_8)
				.build();

		notificationLogRepository.deleteAll();
		pushSubscriptionRepository.deleteAll();
		intakeLogRepository.deleteAll();
		intakeScheduleRepository.deleteAll();
		medicationRepository.deleteAll();
		profileShareRepository.deleteAll();
		profileRepository.deleteAll();
		userRepository.deleteAll();
		inMemoryRefreshTokenStore.clear();

		doAnswer(invocation -> {
			Long userId = invocation.getArgument(0);
			String token = invocation.getArgument(1);
			inMemoryRefreshTokenStore.put(userId, token);
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());

		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(inMemoryRefreshTokenStore.get(invocation.getArgument(0))));

		doAnswer(invocation -> {
			Long userId = invocation.getArgument(0);
			inMemoryRefreshTokenStore.remove(userId);
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		when(kakaoOAuth2Client.provider()).thenReturn(AuthProvider.KAKAO);
		when(googleOAuth2Client.provider()).thenReturn(AuthProvider.GOOGLE);
	}

	/**
	 * 이메일 가입·로그인, Refresh Token 회전 및 구 토큰 재사용 시 탈취 감지(전체 세션 폐기),
	 * 고령자(SENIOR) 자동 분류 프로필 생성, 카카오 OAuth2 신규·재로그인, 보호자 초대 발급·수락 전체 흐름을 검증한다.
	 */
	@Test
	@DisplayName("E2E 시나리오: 회원가입 -> 로그인 -> 토큰 회전(Rotation) -> 프로필 생성 -> 소셜 가입 -> 초대 발급/수락 전체 플로우 검증")
	void endToEndAuthAndProfileShareLifecycle() throws Exception {
		// 1단계: 소유자(OWNER) 이메일 회원가입과 기본 본인(SELF) 프로필 자동 생성을 확인한다.
		MvcResult signupResult = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner@yakieum.com",
								  "password": "Password123!",
								  "name": "홍길동",
								  "birthDate": "1988-04-20",
								  "gender": "MALE"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.email").value("owner@yakieum.com"))
				.andExpect(jsonPath("$.data.name").value("홍길동"))
				.andExpect(jsonPath("$.data.defaultProfileId").isNumber())
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty())
				.andReturn();

		Long ownerSelfProfileId = readLong(signupResult, "$.data.defaultProfileId");

		// 2단계: 이메일 로그인 후 HttpOnly Refresh Token 쿠키 발급을 확인한다.
		MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner@yakieum.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.data.defaultProfileId").value(ownerSelfProfileId))
				.andReturn();

		Cookie loginRefreshCookie = loginResult.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
		assertThat(loginRefreshCookie).isNotNull();
		assertThat(loginRefreshCookie.isHttpOnly()).isTrue();

		// 3단계: Refresh Token 회전(Rotation)과 폐기된 이전 토큰 재사용 시 탈취 감지(401)를 검증한다.
		MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(loginRefreshCookie))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty())
				.andReturn();

		Cookie rotatedRefreshCookie = refreshResult.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
		assertThat(rotatedRefreshCookie).isNotNull();
		assertThat(rotatedRefreshCookie.getValue()).isNotEqualTo(loginRefreshCookie.getValue());

		// 회전으로 폐기된 이전 Refresh Token을 재사용하면 저장된 토큰을 즉시 삭제하고 401을 반환한다.
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(loginRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 탈취 감지로 서버 측 저장 토큰이 폐기되었으므로 정상 회전됐던 쿠키도 함께 무효화된다.
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(rotatedRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 후속 API 호출을 위해 다시 로그인해 유효한 Access Token을 발급받는다.
		MvcResult reloginResult = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner@yakieum.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isOk())
				.andReturn();
		String ownerAccessToken = readString(reloginResult, "$.data.accessToken");

		// 4단계: 내 정보 수정(PATCH /api/v1/users/me)이 정상 반영되는지 검증한다.
		mockMvc.perform(patch("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAccessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "홍길동",
								  "pushEnabled": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(false));

		// 5단계: 부모님(PARENT) 복용 대상자 프로필을 생성하고 고령자(SENIOR) 자동 분류를 확인한다.
		MvcResult createMotherProfileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAccessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "어머니",
								  "relationship": "PARENT",
								  "birthDate": "1952-03-10",
								  "gender": "FEMALE",
								  "allergyMemo": "페니실린 발진 이력",
								  "morningSlotTime": "07:30",
								  "lunchSlotTime": "12:00",
								  "dinnerSlotTime": "18:00",
								  "bedtimeSlotTime": "21:30",
								  "missedThresholdMinutes": 90
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.name").value("어머니"))
				.andExpect(jsonPath("$.data.relationship").value("PARENT"))
				.andExpect(jsonPath("$.data.ageGroupWarningTarget").value("SENIOR"))
				.andExpect(jsonPath("$.data.morningSlotTime").value("07:30:00"))
				.andExpect(jsonPath("$.data.myRole").value("OWNER"))
				.andReturn();

		Long motherProfileId = readLong(createMotherProfileResult, "$.data.profileId");

		// 6단계: 카카오 OAuth2 소셜 로그인으로 편집 보호자(CAREGIVER_EDITOR 대상)의 신규 가입과 재로그인을 검증한다.
		when(kakaoOAuth2Client.fetchUserProfile(eq("kakao-auth-code-1"), any()))
				.thenReturn(new OAuth2UserProfile(
						AuthProvider.KAKAO,
						"kakao-uid-9001",
						"caregiver_editor@kakao.com",
						"김배우자"
				));

		MvcResult kakaoFirstLoginResult = mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "kakao-auth-code-1",
								  "redirectUri": "http://localhost:3000/auth/callback/kakao"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.authProvider").value("KAKAO"))
				.andExpect(jsonPath("$.data.isNewUser").value(true))
				.andExpect(jsonPath("$.data.defaultProfileId").isNumber())
				.andReturn();

		String editorAccessToken = readString(kakaoFirstLoginResult, "$.data.accessToken");

		// 동일 소셜 계정으로 재로그인하면 isNewUser가 false로 반환되는지 확인한다.
		mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "kakao-auth-code-1"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.isNewUser").value(false));

		// 7단계: 열람 전용 보호자(VIEWER 대상) 계정을 생성한다.
		String viewerAccessToken = signupAndGetAccessToken("viewer@yakieum.com", "박동생");

		// 8단계: 소유자가 CAREGIVER_EDITOR 및 VIEWER 초대 코드를 발급하고 각 보호자가 수락한다.
		MvcResult editorInviteResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAccessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "CAREGIVER_EDITOR",
								  "receiveMissedAlert": true,
								  "validHours": 24
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("PENDING"))
				.andReturn();
		String editorInviteCode = readString(editorInviteResult, "$.data.inviteCode");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorAccessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(editorInviteCode)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileId").value(motherProfileId))
				.andExpect(jsonPath("$.data.profileName").value("어머니"))
				.andExpect(jsonPath("$.data.ownerName").value("홍길동"))
				.andExpect(jsonPath("$.data.shareRole").value("CAREGIVER_EDITOR"))
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));

		MvcResult viewerInviteResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerAccessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "VIEWER",
								  "receiveMissedAlert": false,
								  "validHours": 24
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		String viewerInviteCode = readString(viewerInviteResult, "$.data.inviteCode");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerAccessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(viewerInviteCode)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileId").value(motherProfileId))
				.andExpect(jsonPath("$.data.shareRole").value("VIEWER"))
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));

		// 9단계: 보호자 목록 조회 시 본인(SELF) 프로필과 공유받은 어머니 프로필이 역할 정보와 함께 합산되는지 확인한다.
		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorAccessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[0].relationship").value("SELF"))
				.andExpect(jsonPath("$.data[0].myRole").value("OWNER"))
				.andExpect(jsonPath("$.data[1].profileId").value(motherProfileId))
				.andExpect(jsonPath("$.data[1].myRole").value("CAREGIVER_EDITOR"))
				.andExpect(jsonPath("$.data[1].isShared").value(true))
				.andExpect(jsonPath("$.data[1].ownerName").value("홍길동"));

		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerAccessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[1].profileId").value(motherProfileId))
				.andExpect(jsonPath("$.data[1].myRole").value("VIEWER"))
				.andExpect(jsonPath("$.data[1].isShared").value(true));
	}

	/**
	 * OWNER, CAREGIVER_EDITOR, VIEWER, 무권한 제3자(STRANGER) 4개 주체 간 프로필·약물·스케줄·공유 설정의
	 * 읽기·쓰기·소유자 전용 경계와 대기 초대 코드 마스킹 및 권한 상승 차단을 검증한다.
	 */
	@Test
	@DisplayName("RBAC 통합 검증: OWNER, CAREGIVER_EDITOR, VIEWER, 무권한 제3자(STRANGER) 간 읽기/쓰기/소유자 전용 권한 및 403 FORBIDDEN 차단 검증")
	void rbacEnforcementAcrossOwnerEditorViewerAndStranger() throws Exception {
		String ownerToken = signupAndGetAccessToken("owner2@yakieum.com", "김소유");
		String editorToken = signupAndGetAccessToken("editor2@yakieum.com", "이편집");
		String viewerToken = signupAndGetAccessToken("viewer2@yakieum.com", "박열람");
		String strangerToken = signupAndGetAccessToken("stranger2@yakieum.com", "최타인");

		// 소유자가 소아(CHILD) 자동 분류 대상 자녀 프로필을 생성한다.
		MvcResult childProfileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "김아기",
								  "relationship": "CHILD",
								  "birthDate": "2022-07-01",
								  "gender": "MALE"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.ageGroupWarningTarget").value("CHILD"))
				.andReturn();
		Long childProfileId = readLong(childProfileResult, "$.data.profileId");

		// 편집 보호자(CAREGIVER_EDITOR)와 열람 보호자(VIEWER)를 각각 초대·수락한다.
		Long editorShareId = inviteAndAccept(ownerToken, editorToken, childProfileId, "CAREGIVER_EDITOR");
		Long viewerShareId = inviteAndAccept(ownerToken, viewerToken, childProfileId, "VIEWER");
		// 비소유자 조회 시 미수락(PENDING) 초대 코드 마스킹 여부를 검증하기 위해 대기 초대 1건을 추가 발급한다.
		mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "VIEWER",
								  "receiveMissedAlert": true
								}
								"""))
				.andExpect(status().isCreated());

		// =========================================================================
		// 1단계: CAREGIVER_EDITOR는 조회와 프로필·약물·스케줄 쓰기를 허용하고 OWNER 전용 API는 403으로 차단한다.
		// =========================================================================
		mockMvc.perform(get("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.myRole").value("CAREGIVER_EDITOR"));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "morningSlotTime": "08:30",
								  "allergyMemo": "계란 알레르기 주의"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.morningSlotTime").value("08:30:00"))
				.andExpect(jsonPath("$.data.allergyMemo").value("계란 알레르기 주의"));

		mockMvc.perform(post("/test/rbac/profiles/{profileId}/medications", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data").value("MEDICATION_WRITE_ALLOWED:CAREGIVER_EDITOR"));

		mockMvc.perform(patch("/test/rbac/profiles/{profileId}/schedules", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data").value("SCHEDULE_WRITE_ALLOWED:CAREGIVER_EDITOR"));

		// CAREGIVER_EDITOR가 OWNER 전용 API(초대 발급, 프로필 삭제, 역할 변경)를 호출하면 403 PROFILE_OWNER_ONLY로 차단한다.
		mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_OWNER_ONLY.getCode()));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_OWNER_ONLY.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/shares/{shareId}", childProfileId, editorShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "VIEWER"
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_OWNER_ONLY.getCode()));

		// =========================================================================
		// 2단계: VIEWER는 조회와 본인 알림 설정만 허용하고 프로필·약물·스케줄 수정 및 권한 상승 시도는 403으로 차단한다.
		// =========================================================================
		mockMvc.perform(get("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.myRole").value("VIEWER"));

		// OWNER가 공유 목록을 조회하면 대기 중(PENDING) 초대 코드가 그대로 노출된다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/shares", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].status").value("PENDING"))
				.andExpect(jsonPath("$.data[0].inviteCode").isNotEmpty());

		// VIEWER가 공유 목록을 조회하면 목록 자체는 허용하되 타인이 악용할 수 있는 대기 inviteCode는 마스킹한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/shares", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].status").value("PENDING"))
				.andExpect(jsonPath("$.data[0].inviteCode").doesNotExist());

		// VIEWER가 본인의 미복용 알림 수신 여부(receiveMissedAlert)만 변경하는 요청은 200 OK로 허용한다.
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/shares/{shareId}", childProfileId, viewerShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "receiveMissedAlert": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.receiveMissedAlert").value(false));

		// VIEWER가 프로필이나 생활 슬롯을 수정하려 하면 403 PROFILE_ACCESS_DENIED로 차단한다.
		mockMvc.perform(patch("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "morningSlotTime": "09:00",
								  "missedThresholdMinutes": 60
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// VIEWER가 약물 등록·수정을 시도하면 403 PROFILE_ACCESS_DENIED로 차단한다.
		mockMvc.perform(post("/test/rbac/profiles/{profileId}/medications", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// VIEWER가 복약 스케줄 등록·수정을 시도하면 403 PROFILE_ACCESS_DENIED로 차단한다.
		mockMvc.perform(patch("/test/rbac/profiles/{profileId}/schedules", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// VIEWER가 자신의 shareRole을 CAREGIVER_EDITOR로 권한 상승시키려 하면 403 PROFILE_OWNER_ONLY로 차단한다.
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/shares/{shareId}", childProfileId, viewerShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "CAREGIVER_EDITOR"
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_OWNER_ONLY.getCode()));

		// =========================================================================
		// 3단계: 무권한 제3자(STRANGER)의 모든 프로필·약물·스케줄·공유 접근을 403으로 차단한다.
		// =========================================================================
		mockMvc.perform(get("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "불법수정"
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(post("/test/rbac/profiles/{profileId}/medications", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(patch("/test/rbac/profiles/{profileId}/schedules", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_OWNER_ONLY.getCode()));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/shares", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/shares/{shareId}", childProfileId, viewerShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "receiveMissedAlert": false
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/shares/{shareId}", childProfileId, viewerShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + strangerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));
	}

	/**
	 * 기본 본인(SELF) 프로필 보호, 자가 수락·기사용 코드 재사용·중복 수락 예외,
	 * 공유 회수 직후 접근 차단 및 재초대 시 유니크 제약 충돌 없는 권한 복구를 검증한다.
	 */
	@Test
	@DisplayName("초대 코드 예외, 기본 SELF 프로필 보호, 공유 회수(REVOKED) 후 접근 차단 및 재초대 복구 통합 검증")
	void inviteSecurityEdgeCasesAndRevocationAccessBlock() throws Exception {
		MvcResult ownerSignup = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner3@yakieum.com",
								  "password": "Password123!",
								  "name": "박소유"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		String ownerToken = readString(ownerSignup, "$.data.accessToken");
		Long ownerSelfProfileId = readLong(ownerSignup, "$.data.defaultProfileId");

		String caregiverToken = signupAndGetAccessToken("caregiver3@yakieum.com", "정간병");
		String anotherUserToken = signupAndGetAccessToken("another3@yakieum.com", "한별도");

		// 1단계: 기본 본인(SELF) 프로필 삭제와 relationship 변경 시도를 400으로 차단한다.
		mockMvc.perform(delete("/api/v1/profiles/{profileId}", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "relationship": "OTHER"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN.getCode()));

		// 2단계: 소유자 본인이 자신의 초대 코드를 수락하려 하면 409 SHARE_ALREADY_MEMBER를 반환한다.
		MvcResult inviteResult1 = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isCreated())
				.andReturn();
		String inviteCode1 = readString(inviteResult1, "$.data.inviteCode");
		Long shareId1 = readLong(inviteResult1, "$.data.shareId");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode1)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value(ErrorCode.SHARE_ALREADY_MEMBER.getCode()));

		// 3단계: 이미 수락 완료(ACCEPTED)된 초대 코드를 제3자가 재사용하면 400 SHARE_INVITE_INVALID로 차단한다.
		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode1)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + anotherUserToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode1)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.SHARE_INVITE_INVALID.getCode()));

		// 4단계: 이미 공유 멤버인 보호자가 새 초대 코드로 중복 수락하면 409 SHARE_ALREADY_MEMBER를 반환한다.
		MvcResult inviteResult2 = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isCreated())
				.andReturn();
		String inviteCode2 = readString(inviteResult2, "$.data.inviteCode");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode2)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value(ErrorCode.SHARE_ALREADY_MEMBER.getCode()));

		// 5단계: 소유자가 공유를 회수하면 직후 보호자의 프로필 접근이 즉시 403으로 차단된다.
		mockMvc.perform(delete("/api/v1/profiles/{profileId}/shares/{shareId}", ownerSelfProfileId, shareId1)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/profiles/{profileId}", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// 6단계: 회수된 보호자가 새 초대 코드로 재수락하면 유니크 제약 충돌 없이 접근 권한이 정상 복구된다.
		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode2)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));

		mockMvc.perform(get("/api/v1/profiles/{profileId}", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken))
				.andExpect(status().isOk());
	}

	/**
	 * 미인증 요청 차단(401), Refresh Token을 Authorization Bearer 헤더에 오용하는 토큰 교차 공격 차단(401),
	 * 로그아웃 직후 Refresh 쿠키 무효화를 검증한다.
	 */
	@Test
	@DisplayName("보안 필터 체인 통합 검증: 미인증 요청 차단(401), Refresh Token의 Bearer 헤더 오용 차단(401) 및 로그아웃 후 토큰 폐기 검증")
	void securityFilterAndTokenMisuseIntegrationCheck() throws Exception {
		MvcResult signupResult = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "sec_user@yakieum.com",
								  "password": "Password123!",
								  "name": "보안검증"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();

		Long userId = readLong(signupResult, "$.data.userId");
		String accessToken = readString(signupResult, "$.data.accessToken");
		Cookie refreshCookie = signupResult.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
		assertThat(refreshCookie).isNotNull();

		// 1단계: 미인증 상태로 보호 API에 접근하면 401 AUTH_UNAUTHORIZED를 반환한다.
		mockMvc.perform(get("/api/v1/profiles"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 2단계: Refresh Token을 Bearer 헤더에 넣어 교차 오용하면 토큰 타입 검증에서 401로 차단한다.
		String rawRefreshToken = jwtTokenProvider.createRefreshToken(userId);
		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + rawRefreshToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 3단계: 로그아웃 후 기존 refresh_token 쿠키로 재발급을 시도하면 401로 거부한다.
		mockMvc.perform(post("/api/v1/auth/logout")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE));

		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(refreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));
	}

	/**
	 * TASK-P08-DEV-01 회귀 방지 테스트이다.
	 * LOCAL 비밀번호 변경 시 기존 세션 폐기와 회원탈퇴 시 본인 소유 데이터 연쇄 물리 삭제,
	 * 타인 프로필의 대리 복약 체크 이력 보존(checkedByUser NULL 처리) 및 소셜 계정 무비밀번호 탈퇴를 검증한다.
	 */
	@Test
	@DisplayName("TASK-P08-DEV-01: LOCAL 비밀번호 변경(세션 폐기) 및 회원탈퇴(옵션 A Hard Delete + 타인 프로필 checkedByUser NULL 보존 + 소유 데이터 연쇄 삭제) E2E 검증")
	void passwordChangeAndAccountWithdrawalHardDeleteWithFkCleanup() throws Exception {
		// 1단계: 소유자·보호자 LOCAL 계정과 소셜(KAKAO) 계정을 각각 생성한다.
		String ownerToken = signupAndGetAccessToken("p08_owner@yakieum.com", "김소유자");

		MvcResult caregiverSignup = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_caregiver@yakieum.com",
								  "password": "Password123!",
								  "name": "이보호자"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long caregiverUserId = readLong(caregiverSignup, "$.data.userId");
		Long caregiverSelfProfileId = readLong(caregiverSignup, "$.data.defaultProfileId");
		String caregiverToken = readString(caregiverSignup, "$.data.accessToken");
		Cookie caregiverRefreshCookie = caregiverSignup.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
		assertThat(caregiverRefreshCookie).isNotNull();

		when(kakaoOAuth2Client.fetchUserProfile(eq("kakao-p08-code"), any()))
				.thenReturn(new OAuth2UserProfile(
						AuthProvider.KAKAO,
						"kakao-p08-999",
						"p08_kakao@kakao.com",
						"박소셜"
				));
		MvcResult socialLogin = mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "kakao-p08-code"
								}
								"""))
				.andExpect(status().isOk())
				.andReturn();
		Long socialUserId = readLong(socialLogin, "$.data.userId");
		String socialToken = readString(socialLogin, "$.data.accessToken");

		// 2단계: 소셜 계정 비밀번호 변경 차단(400), 비밀번호 불일치 차단(400), 정상 변경(200) 및 기존 세션 폐기를 검증한다.
		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!",
								  "newPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_CHANGE_NOT_ALLOWED.getCode()));

		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "WrongPassword!",
								  "newPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_MISMATCH.getCode()));

		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!",
								  "newPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		// 비밀번호 변경 직후 기존 Refresh Token이 폐기되었는지 확인한다.
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(caregiverRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 기존 비밀번호 로그인은 401로 거부하고 변경된 비밀번호 로그인만 200으로 허용한다.
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_caregiver@yakieum.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_INVALID_CREDENTIALS.getCode()));

		MvcResult caregiverRelogin = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_caregiver@yakieum.com",
								  "password": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk())
				.andReturn();
		Cookie newCaregiverRefreshCookie = caregiverRelogin.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);

		// 3단계: 소유자 프로필("어머니")에 약물·스케줄·복약기록을 만든 뒤 보호자가 대리 복약 체크(checkedByUser = caregiver)를 수행한다.
		MvcResult motherProfileRes = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "어머니",
								  "relationship": "PARENT"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long motherProfileId = readLong(motherProfileRes, "$.data.profileId");
		inviteAndAccept(ownerToken, caregiverToken, motherProfileId, "CAREGIVER_EDITOR");

		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		MvcResult motherMedRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "혈압약",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long motherMedId = readLong(motherMedRes, "$.data.medicationId");

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "MORNING",
								  "mealTiming": "AFTER_MEAL",
								  "startDate": "%s"
								}
								""".formatted(motherMedId, today)))
				.andExpect(status().isCreated());

		MvcResult motherLogsRes = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andReturn();
		Long motherLogId = readLong(motherLogsRes, "$.data.logs[0].logId");

		// 보호자가 어머니의 당일 복약 기록을 TAKEN으로 대리 체크한다.
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, motherLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "note": "보호자 대리 확인"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.checkedByUserName").value("이보호자"));

		// 4단계: 보호자 본인 소유 프로필에도 약물·스케줄·복약기록과 Web Push 구독을 등록해 연쇄 삭제 대상을 구성한다.
		MvcResult cgMedRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", caregiverSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "비타민C",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long cgMedId = readLong(cgMedRes, "$.data.medicationId");

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", caregiverSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "MORNING",
								  "mealTiming": "AFTER_MEAL",
								  "startDate": "%s"
								}
								""".formatted(cgMedId, today)))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "https://push.example.com/p08-caregiver",
								  "p256dh": "p256dh-key",
								  "auth": "auth-key"
								}
								"""))
				.andExpect(status().isCreated());

		// 5단계: LOCAL 보호자 회원탈퇴 시 비밀번호 불일치는 400으로 차단하고 일치 시 200 OK와 쿠키 만료를 반환한다.
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "WrongPassword!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_MISMATCH.getCode()));

		MvcResult withdrawRes = mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andReturn();
		assertThat(withdrawRes.getResponse().getHeader(HttpHeaders.SET_COOKIE))
				.contains("refresh_token=")
				.contains("Max-Age=0");

		// 6단계: 탈퇴 직후 후속 내 정보 조회(404)와 Refresh 재발급(401)이 모두 차단되는지 검증한다.
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_NOT_FOUND.getCode()));

		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(newCaregiverRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 탈퇴한 보호자의 소유 프로필·약물·스케줄·로그·공유·푸시 구독이 FK 제약 오류 없이 물리 삭제되었는지 확인한다.
		assertThat(userRepository.findById(caregiverUserId)).isEmpty();
		assertThat(profileRepository.findById(caregiverSelfProfileId)).isEmpty();
		assertThat(medicationRepository.findById(cgMedId)).isEmpty();
		assertThat(pushSubscriptionRepository.findByEndpoint("https://push.example.com/p08-caregiver")).isEmpty();

		// 타인(소유자)의 "어머니" 프로필 복약 이력은 TAKEN 상태를 보존하고 checkedByUser 참조만 null로 해제되었는지 확인한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs[0].logId").value(motherLogId))
				.andExpect(jsonPath("$.data.logs[0].status").value("TAKEN"))
				.andExpect(jsonPath("$.data.logs[0].checkedByUserName").doesNotExist())
				.andExpect(jsonPath("$.data.logs[0].note").value("보호자 대리 확인"));

		// 7단계: 소셜 계정(KAKAO)은 비밀번호 요청 바디 없이 즉시 회원탈퇴가 허용되는지 검증한다.
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken))
				.andExpect(status().isOk());
		assertThat(userRepository.findById(socialUserId)).isEmpty();
	}

	private String signupAndGetAccessToken(String email, String name) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "Password123!",
								  "name": "%s"
								}
								""".formatted(email, name)))
				.andExpect(status().isCreated())
				.andReturn();
		return readString(result, "$.data.accessToken");
	}

	private Long inviteAndAccept(
			String ownerToken,
			String caregiverToken,
			Long profileId,
			String shareRole
	) throws Exception {
		MvcResult inviteResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "%s",
								  "receiveMissedAlert": true,
								  "validHours": 24
								}
								""".formatted(shareRole)))
				.andExpect(status().isCreated())
				.andReturn();

		String inviteCode = readString(inviteResult, "$.data.inviteCode");
		Long shareId = readLong(inviteResult, "$.data.shareId");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));

		return shareId;
	}

	private String readString(MvcResult result, String jsonPathExpr) throws Exception {
		String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		return JsonPath.read(content, jsonPathExpr);
	}

	private Long readLong(MvcResult result, String jsonPathExpr) throws Exception {
		String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		Number number = JsonPath.read(content, jsonPathExpr);
		return number.longValue();
	}

	/**
	 * 약물(Medication) 및 복약 스케줄(IntakeSchedule) 쓰기 요청 시 ProfileAccessValidator.validateEditorOrAbove
	 * 가드가 VIEWER 및 무권한 제3자를 403 FORBIDDEN으로 차단하는지 통합 검증하기 위한 테스트 전용 컨트롤러 설정이다.
	 */
	@TestConfiguration
	static class RbacGuardProbeConfig {

		@RestController
		@RequiredArgsConstructor
		static class RbacMedicationScheduleGuardProbeController {

			private final ProfileAccessValidator profileAccessValidator;

			@PostMapping("/test/rbac/profiles/{profileId}/medications")
			public ApiResponse<String> probeMedicationWrite(
					@AuthenticationPrincipal CustomUserPrincipal principal,
					@PathVariable Long profileId
			) {
				ProfileAccessContext context = profileAccessValidator.validateEditorOrAbove(
						profileId,
						principal.userId()
				);
				return ApiResponse.ok("MEDICATION_WRITE_ALLOWED:" + context.myRole().name());
			}

			@PatchMapping("/test/rbac/profiles/{profileId}/schedules")
			public ApiResponse<String> probeScheduleWrite(
					@AuthenticationPrincipal CustomUserPrincipal principal,
					@PathVariable Long profileId
			) {
				ProfileAccessContext context = profileAccessValidator.validateEditorOrAbove(
						profileId,
						principal.userId()
				);
				return ApiResponse.ok("SCHEDULE_WRITE_ALLOWED:" + context.myRole().name());
			}
		}
	}
}
