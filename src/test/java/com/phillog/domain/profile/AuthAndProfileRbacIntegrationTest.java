package com.phillog.domain.profile;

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
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.client.GoogleOAuth2Client;
import com.phillog.domain.user.client.KakaoOAuth2Client;
import com.phillog.domain.user.client.OAuth2UserProfile;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.common.ApiResponse;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.security.CustomUserPrincipal;
import com.phillog.global.security.JwtTokenProvider;
import com.phillog.global.security.RefreshTokenCookieProvider;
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
 * TASK-P02-QA-01: 인증(JWT/OAuth2) 및 다중 프로필·공유 권한(RBAC) 엔드투엔드 통합 QA 검증 테스트.
 */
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

	@Test
	@DisplayName("E2E 시나리오: 회원가입 -> 로그인 -> 토큰 회전(Rotation) -> 프로필 생성 -> 소셜 가입 -> 초대 발급/수락 전체 플로우 검증")
	void endToEndAuthAndProfileShareLifecycle() throws Exception {
		// 1. 소유자(OWNER) 이메일 회원가입 및 기본 본인(SELF) 프로필 자동 생성 확인
		MvcResult signupResult = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner@phillog.com",
								  "password": "Password123!",
								  "name": "홍길동",
								  "birthDate": "1988-04-20",
								  "gender": "MALE"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.email").value("owner@phillog.com"))
				.andExpect(jsonPath("$.data.name").value("홍길동"))
				.andExpect(jsonPath("$.data.defaultProfileId").isNumber())
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty())
				.andReturn();

		Long ownerSelfProfileId = readLong(signupResult, "$.data.defaultProfileId");

		// 2. 이메일 로그인 수행
		MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner@phillog.com",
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

		// 3. 토큰 재발급(Rotation) 및 회전된 이전 Refresh Token 재사용 시 탈취 감지(401) 검증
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

		// 폐기된 이전 Refresh Token 재사용 시도 -> 저장 토큰 즉시 폐기 및 401 응답 확인
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(loginRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 저장된 토큰이 폐기되었으므로 회전됐던 쿠키도 더 이상 사용할 수 없음 확인
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(rotatedRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 다시 로그인하여 유효한 Access Token 확보
		MvcResult reloginResult = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner@phillog.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isOk())
				.andReturn();
		String ownerAccessToken = readString(reloginResult, "$.data.accessToken");

		// 4. 내 정보 조회 및 수정 검증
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

		// 5. 부모님(PARENT) 복용 대상자 프로필 추가 생성 (고령자 SENIOR 자동 분류 확인)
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

		// 6. 카카오 OAuth2 소셜 로그인으로 편집 보호자(CAREGIVER_EDITOR 대상) 자동 가입 및 재로그인 검증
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

		// 동일 소셜 계정 재로그인 시 isNewUser == false 확인
		mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "kakao-auth-code-1"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.isNewUser").value(false));

		// 7. 열람 전용 보호자(VIEWER 대상) 회원가입
		String viewerAccessToken = signupAndGetAccessToken("viewer@phillog.com", "박동생");

		// 8. 소유자가 어머니 프로필에 대해 CAREGIVER_EDITOR 초대 코드와 VIEWER 초대 코드 발급 후 각각 수락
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

		// 9. 보호자들의 접근 가능 프로필 목록 조회 시 본인(SELF) + 공유받은 어머니 프로필 합산 확인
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

	@Test
	@DisplayName("RBAC 통합 검증: OWNER, CAREGIVER_EDITOR, VIEWER, 무권한 제3자(STRANGER) 간 읽기/쓰기/소유자 전용 권한 및 403 FORBIDDEN 차단 검증")
	void rbacEnforcementAcrossOwnerEditorViewerAndStranger() throws Exception {
		String ownerToken = signupAndGetAccessToken("owner2@phillog.com", "김소유");
		String editorToken = signupAndGetAccessToken("editor2@phillog.com", "이편집");
		String viewerToken = signupAndGetAccessToken("viewer2@phillog.com", "박열람");
		String strangerToken = signupAndGetAccessToken("stranger2@phillog.com", "최타인");

		// 소유자가 자녀(CHILD) 프로필 생성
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

		// CAREGIVER_EDITOR 초대 및 수락
		Long editorShareId = inviteAndAccept(ownerToken, editorToken, childProfileId, "CAREGIVER_EDITOR");
		// VIEWER 초대 및 수락
		Long viewerShareId = inviteAndAccept(ownerToken, viewerToken, childProfileId, "VIEWER");
		// 추가 미수락 PENDING 초대 코드 생성 (비소유자 조회 시 inviteCode 마스킹 검증용)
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
		// 1. CAREGIVER_EDITOR 권한 검증 (조회/프로필 슬롯 수정/약물·스케줄 수정 허용, OWNER 전용은 403 차단)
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

		// CAREGIVER_EDITOR가 OWNER 전용 API(초대 발급, 프로필 삭제, 역할 변경) 호출 시 403 PROFILE_OWNER_ONLY 차단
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
		// 2. VIEWER 권한 검증 (조회 및 본인 알림 설정만 허용, 프로필/약물/스케줄 수정 시 403 FORBIDDEN 차단)
		// =========================================================================
		mockMvc.perform(get("/api/v1/profiles/{profileId}", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.myRole").value("VIEWER"));

		// OWNER가 공유 목록 조회 시 대기 중(PENDING, 최신순 data[0])인 inviteCode가 노출됨을 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/shares", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].status").value("PENDING"))
				.andExpect(jsonPath("$.data[0].inviteCode").isNotEmpty());

		// VIEWER가 공유 목록 조회 시 200 OK를 반환하되 대기 중인 inviteCode는 마스킹(null)되어야 함
		mockMvc.perform(get("/api/v1/profiles/{profileId}/shares", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].status").value("PENDING"))
				.andExpect(jsonPath("$.data[0].inviteCode").doesNotExist());

		// VIEWER가 본인의 미복용 알림 수신 여부(receiveMissedAlert)만 수정하는 것은 200 OK 허용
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

		// [DoD 핵심] VIEWER가 프로필/생활 슬롯 스케줄 수정 시도 시 403 FORBIDDEN (PROFILE_ACCESS_DENIED) 차단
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

		// [DoD 핵심] VIEWER가 약물 등록/수정 시도 시 403 FORBIDDEN (PROFILE_ACCESS_DENIED) 차단
		mockMvc.perform(post("/test/rbac/profiles/{profileId}/medications", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// [DoD 핵심] VIEWER가 복약 스케줄 등록/수정 시도 시 403 FORBIDDEN (PROFILE_ACCESS_DENIED) 차단
		mockMvc.perform(patch("/test/rbac/profiles/{profileId}/schedules", childProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// VIEWER가 자신의 shareRole을 CAREGIVER_EDITOR로 권한 상승 시도 시 403 FORBIDDEN (PROFILE_OWNER_ONLY) 차단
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
		// 3. 무권한 제3자(STRANGER) 타인 프로필 접근 및 수정/삭제 시도 시 403 FORBIDDEN 차단 검증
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

	@Test
	@DisplayName("초대 코드 예외, 기본 SELF 프로필 보호, 공유 회수(REVOKED) 후 접근 차단 및 재초대 복구 통합 검증")
	void inviteSecurityEdgeCasesAndRevocationAccessBlock() throws Exception {
		MvcResult ownerSignup = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "owner3@phillog.com",
								  "password": "Password123!",
								  "name": "박소유"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		String ownerToken = readString(ownerSignup, "$.data.accessToken");
		Long ownerSelfProfileId = readLong(ownerSignup, "$.data.defaultProfileId");

		String caregiverToken = signupAndGetAccessToken("caregiver3@phillog.com", "정간병");
		String anotherUserToken = signupAndGetAccessToken("another3@phillog.com", "한별도");

		// 1. 기본 본인(SELF) 프로필 삭제 시도 및 relationship 변경 시도 차단(400 PROFILE_SELF_DELETE_FORBIDDEN)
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

		// 2. 초대 코드 발급 후 소유자 본인이 수락 시도 -> 409 SHARE_ALREADY_MEMBER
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

		// 3. 보호자가 정상 수락 후, 이미 ACCEPTED된 동일 코드로 제3자가 수락 시도 -> 400 SHARE_INVITE_INVALID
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

		// 4. 이미 공유 수락한 보호자가 새 초대 코드로 중복 수락 시도 -> 409 SHARE_ALREADY_MEMBER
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

		// 5. 소유자가 공유를 회수(DELETE)한 직후 보호자의 프로필 조회 시도 -> 즉시 403 FORBIDDEN 차단
		mockMvc.perform(delete("/api/v1/profiles/{profileId}/shares/{shareId}", ownerSelfProfileId, shareId1)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/profiles/{profileId}", ownerSelfProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// 6. 회수된 보호자가 새 초대 코드(inviteCode2)로 재수락 시 Unique 제약 충돌 없이 정상 복구 확인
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

	@Test
	@DisplayName("보안 필터 체인 통합 검증: 미인증 요청 차단(401), Refresh Token의 Bearer 헤더 오용 차단(401) 및 로그아웃 후 토큰 폐기 검증")
	void securityFilterAndTokenMisuseIntegrationCheck() throws Exception {
		MvcResult signupResult = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "sec_user@phillog.com",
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

		// 1. 미인증 상태로 프로필 API 접근 시 401 AUTH_UNAUTHORIZED
		mockMvc.perform(get("/api/v1/profiles"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 2. Refresh Token을 Authorization Bearer 헤더에 넣어 호출(토큰 타입 교차 오용) 시 401 차단
		String rawRefreshToken = jwtTokenProvider.createRefreshToken(userId);
		mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + rawRefreshToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 3. 로그아웃(POST /api/v1/auth/logout) 후 기존 refresh_token 쿠키로 재발급 시도 시 401 차단
		mockMvc.perform(post("/api/v1/auth/logout")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE));

		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(refreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));
	}

	@Test
	@DisplayName("TASK-P08-DEV-01: LOCAL 비밀번호 변경(세션 폐기) 및 회원탈퇴(옵션 A Hard Delete + 타인 프로필 checkedByUser NULL 보존 + 소유 데이터 연쇄 삭제) E2E 검증")
	void passwordChangeAndAccountWithdrawalHardDeleteWithFkCleanup() throws Exception {
		// 1. 소유자(owner)와 보호자(caregiver) LOCAL 회원가입 + 소셜 회원(social) OAuth2 로그인
		String ownerToken = signupAndGetAccessToken("p08_owner@phillog.com", "김소유자");

		MvcResult caregiverSignup = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_caregiver@phillog.com",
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

		// 2. 비밀번호 변경 검증: 소셜 계정 차단(400), LOCAL 비밀번호 불일치 차단(400), 정상 변경(200) 및 기존 Refresh Token 폐기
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

		// 비밀번호 변경 후 기존 Refresh Token 폐기 확인
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(caregiverRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 구 비밀번호 로그인 거부(401) 및 신규 비밀번호 로그인 성공(200)
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_caregiver@phillog.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_INVALID_CREDENTIALS.getCode()));

		MvcResult caregiverRelogin = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_caregiver@phillog.com",
								  "password": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk())
				.andReturn();
		Cookie newCaregiverRefreshCookie = caregiverRelogin.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);

		// 3. 소유자 프로필("어머니")에 약물·스케줄·복약기록 생성 후 보호자(CAREGIVER_EDITOR)가 대리 복약 체크(checkedByUser = caregiver)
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

		// 보호자가 어머니 복약 기록을 TAKEN 체크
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

		// 4. 보호자 본인 소유 프로필에도 약물·스케줄·복약기록 및 Web Push 구독 등록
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

		// 5. LOCAL 보호자 회원탈퇴: 비밀번호 불일치 시 400 USER_PASSWORD_MISMATCH, 일치 시 200 OK 및 쿠키 만료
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

		// 6. 탈퇴 후 후속 GET /api/v1/users/me (404 USER_NOT_FOUND) 및 POST /api/v1/auth/refresh (401) 거부 검증
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_NOT_FOUND.getCode()));

		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(newCaregiverRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// 탈퇴한 보호자의 소유 프로필·약물·스케줄·로그·공유·푸시구독 물리 삭제 확인
		assertThat(userRepository.findById(caregiverUserId)).isEmpty();
		assertThat(profileRepository.findById(caregiverSelfProfileId)).isEmpty();
		assertThat(medicationRepository.findById(cgMedId)).isEmpty();
		assertThat(pushSubscriptionRepository.findByEndpoint("https://push.example.com/p08-caregiver")).isEmpty();

		// 타인(소유자)의 "어머니" 프로필 복약 이력은 TAKEN 상태가 보존되고 checkedByUser만 null로 해제됨을 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs[0].logId").value(motherLogId))
				.andExpect(jsonPath("$.data.logs[0].status").value("TAKEN"))
				.andExpect(jsonPath("$.data.logs[0].checkedByUserName").doesNotExist())
				.andExpect(jsonPath("$.data.logs[0].note").value("보호자 대리 확인"));

		// 7. 소셜 계정(KAKAO) 바디 없이 즉시 회원탈퇴 검증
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
	 * 가드가 VIEWER 및 무권한 제3자를 403 FORBIDDEN으로 차단하는지 통합 검증하기 위한 테스트 전용 컨트롤러 설정.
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
