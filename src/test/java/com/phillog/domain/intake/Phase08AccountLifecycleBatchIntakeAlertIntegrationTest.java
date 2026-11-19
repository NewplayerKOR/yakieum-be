package com.phillog.domain.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.WebPushSender;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.client.GoogleOAuth2Client;
import com.phillog.domain.user.client.KakaoOAuth2Client;
import com.phillog.domain.user.client.OAuth2UserProfile;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.security.RefreshTokenCookieProvider;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TASK-P08-QA-01: Phase 08 회원탈퇴(옵션 A Hard Delete + 양방향 FK 정리·동일 계정 재가입),
 * LOCAL 비밀번호 변경(기존 세션 무효화), 일괄 복약 상태 체크(/intake-logs/batch-status 1~30건 경계·멱등 건너뜀·수량 정합성·원자적 롤백·RBAC)
 * 및 가족 대리 복약 완료 실시간 알림(CAREGIVER_TAKEN_ALERT 수신자 정밀 필터링·단건/묶음 페이로드) 통합 E2E QA 검증 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase08AccountLifecycleBatchIntakeAlertIntegrationTest {

	private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");

	@Autowired
	private WebApplicationContext webApplicationContext;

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

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@Autowired
	private JsonMapper jsonMapper;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private KakaoOAuth2Client kakaoOAuth2Client;

	@MockitoBean
	private GoogleOAuth2Client googleOAuth2Client;

	@MockitoBean
	private WebPushSender webPushSender;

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

		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));
	}

	@Test
	@DisplayName("시나리오 1: LOCAL 비밀번호 변경(세션 무효화) 및 회원탈퇴(옵션 A 양방향 FK 정리·타인 프로필 체크 이력 보존·동일 이메일/소셜 계정 재가입) E2E 검증")
	void scenario1PasswordChangeSessionInvalidationWithdrawalFkCleanupAndResignupE2E() throws Exception {
		// 1. 소유자(owner), 공동 보호자(caregiver, LOCAL), 소셜 보호자(socialCaregiver, KAKAO) 가입
		SignupInfo owner = signupAndGetInfo("p08_qa_owner@phillog.com", "김소유");
		SignupInfo caregiver = signupAndGetInfo("p08_qa_caregiver@phillog.com", "이보호자");

		when(kakaoOAuth2Client.fetchUserProfile(eq("kakao-p08-qa-code-1"), any()))
				.thenReturn(new OAuth2UserProfile(
						AuthProvider.KAKAO,
						"kakao-qa-provider-777",
						"p08_qa_social@kakao.com",
						"박소셜보호자"
				));
		MvcResult socialLoginRes = mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "kakao-p08-qa-code-1"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.isNewUser").value(true))
				.andReturn();
		Long socialUserId = readLong(socialLoginRes, "$.data.userId");
		Long socialSelfProfileId = readLong(socialLoginRes, "$.data.defaultProfileId");
		String socialToken = readString(socialLoginRes, "$.data.accessToken");

		// 2. 비밀번호 변경 입력 검증(8자 미만 400), 불일치(400), 소셜 차단(400), 정상 변경(200) 및 기존 Refresh 세션 폐기
		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiver.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!",
								  "newPassword": "short"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiver.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "WrongCurrentPassword!",
								  "newPassword": "UpdatedPassword789!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_MISMATCH.getCode()));

		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!",
								  "newPassword": "UpdatedPassword789!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_CHANGE_NOT_ALLOWED.getCode()));

		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiver.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!",
								  "newPassword": "UpdatedPassword789!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("비밀번호가 변경되었습니다."));

		// 기존 Refresh 쿠키로 재발급 시 401 AUTH_REFRESH_TOKEN_EXPIRED, 구 비밀번호 로그인 시 401 AUTH_INVALID_CREDENTIALS
		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(caregiver.refreshCookie()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_qa_caregiver@phillog.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_INVALID_CREDENTIALS.getCode()));

		MvcResult caregiverRelogin = mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "p08_qa_caregiver@phillog.com",
								  "password": "UpdatedPassword789!"
								}
								"""))
				.andExpect(status().isOk())
				.andReturn();
		String caregiverNewToken = readString(caregiverRelogin, "$.data.accessToken");
		Cookie caregiverNewRefreshCookie = caregiverRelogin.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
		assertThat(caregiverNewRefreshCookie).isNotNull();

		// 3. 양방향 프로필 공유 및 교차 대리 복약 체크 구성
		// 3-A. owner 소유의 "어머니" 프로필을 caregiver 및 socialCaregiver에게 CAREGIVER_EDITOR로 공유
		Long motherProfileId = createSubProfile(owner.accessToken(), "어머니", "PARENT");
		inviteAndAccept(owner.accessToken(), caregiverNewToken, motherProfileId, "CAREGIVER_EDITOR", true);
		inviteAndAccept(owner.accessToken(), socialToken, motherProfileId, "CAREGIVER_EDITOR", true);

		LocalDate today = LocalDate.now(SEOUL_ZONE);
		Long motherMed1Id = createMedication(owner.accessToken(), motherProfileId, "아침 혈압약", "혈압약", 30.0, 1.0);
		Long motherMed2Id = createMedication(owner.accessToken(), motherProfileId, "저녁 칼슘제", "영양제", 30.0, 1.0);
		createTimeSlotSchedule(owner.accessToken(), motherProfileId, motherMed1Id, "MORNING", today);
		createTimeSlotSchedule(owner.accessToken(), motherProfileId, motherMed2Id, "DINNER", today);

		List<IntakeLog> motherLogs = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(motherProfileId, today);
		assertThat(motherLogs).hasSize(2);
		Long motherLog1Id = motherLogs.get(0).getId();
		Long motherLog2Id = motherLogs.get(1).getId();

		// caregiver가 어머니의 첫 번째 약을 TAKEN 체크, socialCaregiver가 두 번째 약을 SKIPPED 체크
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, motherLog1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverNewToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "actualTakenAt": "2026-11-19T08:05:00+09:00",
								  "note": "이보호자 아침 혈압약 대리 복용 확인"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.checkedByUserId").value(caregiver.userId()))
				.andExpect(jsonPath("$.data.checkedByUserName").value("이보호자"));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, motherLog2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "SKIPPED",
								  "note": "박소셜보호자 저녁 속쓰림으로 건너뜀 기록"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.checkedByUserId").value(socialUserId))
				.andExpect(jsonPath("$.data.checkedByUserName").value("박소셜보호자"));

		// 3-B. 반대로 탈퇴 예정인 caregiver가 소유한 "아버지" 서브 프로필을 owner에게 공유하고 owner가 대리 체크 수행
		// (탈퇴 회원 소유 프로필 하위에 타인 checkedByUser 참조가 존재하는 양방향 FK 케이스 검증)
		Long caregiverFatherProfileId = createSubProfile(caregiverNewToken, "아버지", "PARENT");
		inviteAndAccept(caregiverNewToken, owner.accessToken(), caregiverFatherProfileId, "CAREGIVER_EDITOR", true);
		Long fatherMedId = createMedication(caregiverNewToken, caregiverFatherProfileId, "아버지 당뇨약", "당뇨약", 20.0, 1.0);
		createTimeSlotSchedule(caregiverNewToken, caregiverFatherProfileId, fatherMedId, "MORNING", today);

		List<IntakeLog> fatherLogs = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(caregiverFatherProfileId, today);
		assertThat(fatherLogs).hasSize(1);
		Long fatherLogId = fatherLogs.getFirst().getId();

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", caregiverFatherProfileId, fatherLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "note": "김소유가 이보호자 소유 프로필 대리 체크"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.checkedByUserId").value(owner.userId()));

		registerPushSubscription(owner.accessToken(), "https://push.example.com/p08-qa-owner");
		registerPushSubscription(caregiverNewToken, "https://push.example.com/p08-qa-caregiver");
		registerPushSubscription(socialToken, "https://push.example.com/p08-qa-social");

		// 4. LOCAL 보호자(caregiver) 회원탈퇴 검증: 비밀번호 누락/구 비밀번호 요청 시 400 USER_PASSWORD_MISMATCH
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverNewToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_MISMATCH.getCode()));

		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverNewToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_PASSWORD_MISMATCH.getCode()));

		// 새 비밀번호로 회원탈퇴 성공 (200 OK + refresh_token Max-Age=0 만료 쿠키)
		MvcResult caregiverWithdrawRes = mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverNewToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "UpdatedPassword789!"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("회원탈퇴가 완료되었습니다."))
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andReturn();
		assertThat(caregiverWithdrawRes.getResponse().getHeader(HttpHeaders.SET_COOKIE))
				.contains("refresh_token=")
				.contains("Max-Age=0");

		// 탈퇴 직후 기존 토큰으로 /users/me 호출 시 404 USER_NOT_FOUND, /auth/refresh 호출 시 401 차단
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverNewToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_NOT_FOUND.getCode()));

		mockMvc.perform(post("/api/v1/auth/refresh")
						.cookie(caregiverNewRefreshCookie))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED.getCode()));

		// caregiver의 소유 프로필(SELF + "아버지"), 하위 약물·스케줄·로그, 푸시 구독, User가 모두 물리 삭제되었는지 확인
		assertThat(userRepository.findById(caregiver.userId())).isEmpty();
		assertThat(profileRepository.findById(caregiver.selfProfileId())).isEmpty();
		assertThat(profileRepository.findById(caregiverFatherProfileId)).isEmpty();
		assertThat(medicationRepository.findById(fatherMedId)).isEmpty();
		assertThat(intakeLogRepository.findById(fatherLogId)).isEmpty();
		assertThat(pushSubscriptionRepository.findByEndpoint("https://push.example.com/p08-qa-caregiver")).isEmpty();

		// 5. 소셜 보호자(socialCaregiver)도 바디 없이 즉시 탈퇴
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + socialToken))
				.andExpect(status().isOk());
		assertThat(userRepository.findById(socialUserId)).isEmpty();
		assertThat(profileRepository.findById(socialSelfProfileId)).isEmpty();
		assertThat(pushSubscriptionRepository.findByEndpoint("https://push.example.com/p08-qa-social")).isEmpty();

		// 6. owner의 "어머니" 프로필 데이터 무결성 확인:
		// 두 보호자가 탈퇴했음에도 복약 이력(TAKEN/SKIPPED, actualTakenAt, note, 수량 29.00, 통계)은 100% 보존되고 checkedByUser만 null로 해제됨
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.totalCount").value(2))
				.andExpect(jsonPath("$.data.summary.takenCount").value(1))
				.andExpect(jsonPath("$.data.summary.skippedCount").value(1))
				.andExpect(jsonPath("$.data.logs[0].logId").value(motherLog1Id))
				.andExpect(jsonPath("$.data.logs[0].status").value("TAKEN"))
				.andExpect(jsonPath("$.data.logs[0].checkedByUserName").doesNotExist())
				.andExpect(jsonPath("$.data.logs[0].note").value("이보호자 아침 혈압약 대리 복용 확인"))
				.andExpect(jsonPath("$.data.logs[1].logId").value(motherLog2Id))
				.andExpect(jsonPath("$.data.logs[1].status").value("SKIPPED"))
				.andExpect(jsonPath("$.data.logs[1].checkedByUserName").doesNotExist())
				.andExpect(jsonPath("$.data.logs[1].note").value("박소셜보호자 저녁 속쓰림으로 건너뜀 기록"));

		assertThat(medicationRepository.findById(motherMed1Id).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("29.00");

		// 공유 목록(/shares)에서도 탈퇴한 두 보호자의 ProfileShare 레코드가 물리 삭제되어 빈 목록 반환
		mockMvc.perform(get("/api/v1/profiles/{profileId}/shares", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));

		// 7. 탈퇴한 동일 이메일(LOCAL) 및 동일 소셜 식별자(KAKAO)로 재가입 시 Unique 충돌 없이 신규 가입 성공 검증
		SignupInfo caregiverResignup = signupAndGetInfo("p08_qa_caregiver@phillog.com", "이보호자_재가입");
		assertThat(caregiverResignup.userId()).isNotEqualTo(caregiver.userId());
		assertThat(caregiverResignup.selfProfileId()).isNotEqualTo(caregiver.selfProfileId());

		when(kakaoOAuth2Client.fetchUserProfile(eq("kakao-p08-qa-code-2"), any()))
				.thenReturn(new OAuth2UserProfile(
						AuthProvider.KAKAO,
						"kakao-qa-provider-777",
						"p08_qa_social@kakao.com",
						"박소셜_재가입"
				));
		MvcResult socialResignupRes = mockMvc.perform(post("/api/v1/auth/oauth2/kakao")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "authorizationCode": "kakao-p08-qa-code-2"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.isNewUser").value(true))
				.andReturn();
		Long socialResignupUserId = readLong(socialResignupRes, "$.data.userId");
		assertThat(socialResignupUserId).isNotEqualTo(socialUserId);
	}

	@Test
	@DisplayName("시나리오 2: 일괄 복약 체크(batch-status) 1~30건 경계·중복 제거·혼합 상태 멱등 건너뜀·수량 차감/복원·타 프로필/미존재 404 전체 롤백·RBAC E2E 검증")
	void scenario2BatchIntakeStatusBoundariesIdempotencyQuantityRollbackAndRbacE2E() throws Exception {
		SignupInfo owner = signupAndGetInfo("p08_qa_batch_owner@phillog.com", "김일괄소유");
		SignupInfo editor = signupAndGetInfo("p08_qa_batch_editor@phillog.com", "이일괄편집");
		SignupInfo viewer = signupAndGetInfo("p08_qa_batch_viewer@phillog.com", "박일괄열람");
		SignupInfo revoked = signupAndGetInfo("p08_qa_batch_revoked@phillog.com", "최회수보호자");
		SignupInfo stranger = signupAndGetInfo("p08_qa_batch_stranger@phillog.com", "정제삼자");

		Long motherProfileId = createSubProfile(owner.accessToken(), "어머니", "PARENT");
		mockMvc.perform(patch("/api/v1/profiles/{profileId}", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"missedThresholdMinutes\": 30}"))
				.andExpect(status().isOk());

		inviteAndAccept(owner.accessToken(), editor.accessToken(), motherProfileId, "CAREGIVER_EDITOR", true);
		inviteAndAccept(owner.accessToken(), viewer.accessToken(), motherProfileId, "VIEWER", true);
		Long revokedShareId = inviteAndAccept(owner.accessToken(), revoked.accessToken(), motherProfileId, "CAREGIVER_EDITOR", true);

		// 공유 회수(REVOKED) 처리
		mockMvc.perform(delete("/api/v1/profiles/{profileId}/shares/{shareId}", motherProfileId, revokedShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk());

		LocalDate today = LocalDate.now(SEOUL_ZONE);
		// 잔여 수량 4.0(1회 복용 시 3.0이 되어 lowStockWarning=true 전환되는 경계) 약물 4종 생성
		Long med1Id = createMedication(owner.accessToken(), motherProfileId, "아침약1", "아침묶음", 4.0, 1.0);
		Long med2Id = createMedication(owner.accessToken(), motherProfileId, "아침약2", "아침묶음", 4.0, 1.0);
		Long med3Id = createMedication(owner.accessToken(), motherProfileId, "아침약3", "아침묶음", 10.0, 1.0);
		Long med4Id = createMedication(owner.accessToken(), motherProfileId, "아침약4", "아침묶음", 10.0, 1.0);

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "09:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true}
								  ]
								}
								""".formatted(med1Id, today, med2Id, today, med3Id, today, med4Id, today)))
				.andExpect(status().isCreated());

		List<IntakeLog> logs = intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(motherProfileId, today);
		assertThat(logs).hasSize(4);
		Long log1Id = logs.get(0).getId();
		Long log2Id = logs.get(1).getId();
		Long log3Id = logs.get(2).getId();
		Long log4Id = logs.get(3).getId();

		// 타 프로필(owner의 기본 SELF 프로필) 소속의 별도 IntakeLog 생성
		Long otherProfileMedId = createMedication(owner.accessToken(), owner.selfProfileId(), "본인약", null, 10.0, 1.0);
		createTimeSlotSchedule(owner.accessToken(), owner.selfProfileId(), otherProfileMedId, "MORNING", today);
		Long otherProfileLogId = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(owner.selfProfileId(), today)
				.getFirst()
				.getId();

		// 1. 입력 경계 검증: 빈 배열(0건) -> 400, 31건 초과 -> 400, SNOOZED/MISSED 상태 요청 -> 400 INTAKE_INVALID_STATUS_TRANSITION
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [],
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		String thirtyOneIdsJson = IntStream.rangeClosed(1, 31)
				.mapToObj(String::valueOf)
				.collect(Collectors.joining(", ", "[", "]"));
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": %s,
								  "status": "TAKEN"
								}
								""".formatted(thirtyOneIdsJson)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		for (String invalidStatus : List.of("SNOOZED", "MISSED")) {
			mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{
									  "logIds": [%d],
									  "status": "%s"
									}
									""".formatted(log1Id, invalidStatus)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION.getCode()));
		}

		// 2. RBAC 검증: VIEWER, 회수된 보호자(REVOKED), 제3자(stranger) 모두 403 PROFILE_ACCESS_DENIED 차단
		for (String forbiddenToken : List.of(viewer.accessToken(), revoked.accessToken(), stranger.accessToken())) {
			mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + forbiddenToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{
									  "logIds": [%d],
									  "status": "TAKEN"
									}
									""".formatted(log1Id)))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));
		}

		// 3. 타 프로필 소속 logId(otherProfileLogId) 혼입 시 404 INTAKE_LOG_NOT_FOUND 전체 롤백 검증
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d, %d],
								  "status": "TAKEN"
								}
								""".formatted(log1Id, log2Id, otherProfileLogId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_LOG_NOT_FOUND.getCode()));

		assertThat(intakeLogRepository.findById(log1Id).orElseThrow().getStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(intakeLogRepository.findById(log2Id).orElseThrow().getStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(medicationRepository.findById(med1Id).orElseThrow().getRemainingQuantity()).isEqualByComparingTo("4.00");
		assertThat(medicationRepository.findById(med2Id).orElseThrow().getRemainingQuantity()).isEqualByComparingTo("4.00");

		// 4. 혼합 상태 준비:
		// - log1Id: 단건 TAKEN (수량 4.0 -> 3.0)
		// - log2Id: 배치(processMissedIntakeLogs)로 08:35 KST에 MISSED 전환
		// - log3Id: 단건 SKIPPED (수량 10.0 유지)
		// - log4Id: 09:00 스케줄이므로 SNOOZED 전환
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, log1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\": \"TAKEN\"}"))
				.andExpect(status().isOk());

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, log3Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\": \"SKIPPED\"}"))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze", motherProfileId, log4Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"snoozeMinutes\": 10}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SNOOZED"));

		OffsetDateTime after0830 = ZonedDateTime.of(today, LocalTime.of(8, 35), SEOUL_ZONE).toOffsetDateTime();
		int missedProcessed = intakeNotificationBatchService.processMissedIntakeLogs(after0830);
		assertThat(missedProcessed).isEqualTo(1);
		assertThat(intakeLogRepository.findById(log2Id).orElseThrow().getStatus()).isEqualTo(IntakeStatus.MISSED);

		// 5. [log1Id(이미 TAKEN), log2Id(MISSED), log3Id(SKIPPED), log4Id(SNOOZED), log2Id(중복)] 일괄 TAKEN 요청
		// -> 중복 제거 후 4건: log1Id는 alreadyUpdated=true(수량 3.00 불변), log2Id·log3Id·log4Id 3건은 TAKEN 전이 및 수량 1회 차감
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d, %d, %d, %d],
								  "status": "TAKEN",
								  "actualTakenAt": "2026-11-19T09:15:00+09:00",
								  "note": "혼합 상태 일괄 복용 완료"
								}
								""".formatted(log1Id, log2Id, log3Id, log4Id, log2Id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.targetStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.updatedCount").value(3))
				.andExpect(jsonPath("$.data.skippedCount").value(1))
				.andExpect(jsonPath("$.data.items.length()").value(4))
				.andExpect(jsonPath("$.data.items[0].logId").value(log1Id))
				.andExpect(jsonPath("$.data.items[0].previousStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.items[0].currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.items[0].alreadyUpdated").value(true))
				.andExpect(jsonPath("$.data.items[0].medicationRemainingQuantity").value(3.0))
				.andExpect(jsonPath("$.data.items[0].lowStockWarning").value(true))
				.andExpect(jsonPath("$.data.items[1].logId").value(log2Id))
				.andExpect(jsonPath("$.data.items[1].previousStatus").value("MISSED"))
				.andExpect(jsonPath("$.data.items[1].currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.items[1].alreadyUpdated").value(false))
				.andExpect(jsonPath("$.data.items[1].medicationRemainingQuantity").value(3.0))
				.andExpect(jsonPath("$.data.items[1].lowStockWarning").value(true))
				.andExpect(jsonPath("$.data.items[2].logId").value(log3Id))
				.andExpect(jsonPath("$.data.items[2].previousStatus").value("SKIPPED"))
				.andExpect(jsonPath("$.data.items[2].currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.items[2].alreadyUpdated").value(false))
				.andExpect(jsonPath("$.data.items[2].medicationRemainingQuantity").value(9.0))
				.andExpect(jsonPath("$.data.items[2].lowStockWarning").value(false))
				.andExpect(jsonPath("$.data.items[3].logId").value(log4Id))
				.andExpect(jsonPath("$.data.items[3].previousStatus").value("SNOOZED"))
				.andExpect(jsonPath("$.data.items[3].currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.items[3].alreadyUpdated").value(false))
				.andExpect(jsonPath("$.data.items[3].medicationRemainingQuantity").value(9.0));

		// 6. 일괄 SKIPPED 전이 후 일괄 PENDING 롤백 시 TAKEN 출신 항목만 수량 복원되고 SKIPPED -> PENDING은 수량 불변 검증
		// 먼저 log1Id, log2Id를 SKIPPED로 전환 (TAKEN -> SKIPPED 이므로 수량 3.0 -> 4.0 복원)
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d],
								  "status": "SKIPPED",
								  "note": "일괄 건너뜀 전환"
								}
								""".formatted(log1Id, log2Id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(2))
				.andExpect(jsonPath("$.data.items[0].medicationRemainingQuantity").value(4.0))
				.andExpect(jsonPath("$.data.items[1].medicationRemainingQuantity").value(4.0));

		// 이제 [log1Id(SKIPPED), log3Id(TAKEN)]를 일괄 PENDING으로 롤백:
		// log1Id는 SKIPPED -> PENDING이므로 수량 4.0 그대로 유지, log3Id는 TAKEN -> PENDING이므로 9.0 -> 10.0 복원
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d],
								  "status": "PENDING"
								}
								""".formatted(log1Id, log3Id)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(2))
				.andExpect(jsonPath("$.data.items[0].previousStatus").value("SKIPPED"))
				.andExpect(jsonPath("$.data.items[0].currentStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.items[0].medicationRemainingQuantity").value(4.0))
				.andExpect(jsonPath("$.data.items[1].previousStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.items[1].currentStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.items[1].medicationRemainingQuantity").value(10.0));

		// 7. 30건 최대 경계값(logIds 30건) 일괄 TAKEN 처리 검증
		Long bulkProfileId = createSubProfile(owner.accessToken(), "30건검증프로필", "OTHER");
		Long bulkMedId = createMedication(owner.accessToken(), bulkProfileId, "대량검증약", "대량그룹", 100.0, 1.0);
		String thirtySchedulesJson = IntStream.range(0, 30)
				.mapToObj(i -> """
						{
						  "medicationId": %d,
						  "scheduleType": "EXACT_TIME",
						  "customPlannedTime": "%02d:%02d",
						  "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"],
						  "startDate": "%s",
						  "alarmEnabled": false
						}
						""".formatted(bulkMedId, 6 + (i / 6), (i % 6) * 10, today))
				.collect(Collectors.joining(",\n", "{\"schedules\": [", "]}"));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", bulkProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content(thirtySchedulesJson))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.createdCount").value(30));

		List<Long> thirtyLogIds = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(bulkProfileId, today)
				.stream()
				.map(IntakeLog::getId)
				.toList();
		assertThat(thirtyLogIds).hasSize(30);

		String thirtyLogIdsJson = thirtyLogIds.stream()
				.map(String::valueOf)
				.collect(Collectors.joining(", ", "[", "]"));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", bulkProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": %s,
								  "status": "TAKEN",
								  "note": "30건 최대 경계 일괄 복용 완료"
								}
								""".formatted(thirtyLogIdsJson)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(30))
				.andExpect(jsonPath("$.data.skippedCount").value(0))
				.andExpect(jsonPath("$.data.items.length()").value(30));

		assertThat(medicationRepository.findById(bulkMedId).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("70.00");
	}

	@Test
	@DisplayName("시나리오 3: CAREGIVER_TAKEN_ALERT 수신자 정밀 필터링(본인·수신거부·미수락·회수 제외) 및 공통그룹/이종그룹/미분류 페이로드·무전이 미발송 E2E 검증")
	void scenario3CaregiverTakenAlertRecipientFilteringAndPayloadFormattingE2E() throws Exception {
		SignupInfo owner = signupAndGetInfo("p08_qa_alert_owner@phillog.com", "김본인소유");
		SignupInfo editorOn = signupAndGetInfo("p08_qa_alert_editor_on@phillog.com", "이편집수신");
		SignupInfo viewerOn = signupAndGetInfo("p08_qa_alert_viewer_on@phillog.com", "박열람수신");
		SignupInfo viewerOff = signupAndGetInfo("p08_qa_alert_viewer_off@phillog.com", "최열람거부");
		SignupInfo revokedUser = signupAndGetInfo("p08_qa_alert_revoked@phillog.com", "정회수제외");
		SignupInfo pendingUser = signupAndGetInfo("p08_qa_alert_pending@phillog.com", "한미수락제외");

		Long motherProfileId = createSubProfile(owner.accessToken(), "어머니", "PARENT");
		inviteAndAccept(owner.accessToken(), editorOn.accessToken(), motherProfileId, "CAREGIVER_EDITOR", true);
		inviteAndAccept(owner.accessToken(), viewerOn.accessToken(), motherProfileId, "VIEWER", true);
		inviteAndAccept(owner.accessToken(), viewerOff.accessToken(), motherProfileId, "VIEWER", false);
		Long revokedShareId = inviteAndAccept(owner.accessToken(), revokedUser.accessToken(), motherProfileId, "VIEWER", true);

		// revokedUser 공유 회수
		mockMvc.perform(delete("/api/v1/profiles/{profileId}/shares/{shareId}", motherProfileId, revokedShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk());

		// pendingUser는 초대 코드만 발급하고 수락하지 않은 PENDING 상태
		mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"shareRole\": \"VIEWER\", \"receiveMissedAlert\": true}"))
				.andExpect(status().isCreated());

		registerPushSubscription(owner.accessToken(), "https://push.example.com/p08-alert-owner");
		registerPushSubscription(editorOn.accessToken(), "https://push.example.com/p08-alert-editor-on");
		registerPushSubscription(viewerOn.accessToken(), "https://push.example.com/p08-alert-viewer-on");
		registerPushSubscription(viewerOff.accessToken(), "https://push.example.com/p08-alert-viewer-off");
		registerPushSubscription(revokedUser.accessToken(), "https://push.example.com/p08-alert-revoked");
		registerPushSubscription(pendingUser.accessToken(), "https://push.example.com/p08-alert-pending");

		LocalDate today = LocalDate.now(SEOUL_ZONE);
		Long groupAMed1Id = createMedication(owner.accessToken(), motherProfileId, "아모디핀정", "혈압약", 30.0, 1.0);
		Long groupAMed2Id = createMedication(owner.accessToken(), motherProfileId, "트윈스타정", "혈압약", 30.0, 1.0);
		Long groupBMedId = createMedication(owner.accessToken(), motherProfileId, "메트포르민정", "당뇨약", 30.0, 1.0);
		Long ungroupedMedId = createMedication(owner.accessToken(), motherProfileId, "오메가3", null, 30.0, 1.0);

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true}
								  ]
								}
								""".formatted(groupAMed1Id, today, groupAMed2Id, today, groupBMedId, today, ungroupedMedId, today)))
				.andExpect(status().isCreated());

		List<IntakeLog> logs = intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(motherProfileId, today);
		assertThat(logs).hasSize(4);
		Long logGroupA1 = logs.get(0).getId();
		Long logGroupA2 = logs.get(1).getId();
		Long logGroupB = logs.get(2).getId();
		Long logUngrouped = logs.get(3).getId();

		// 케이스 A: editorOn이 동일 그룹("혈압약") 2건을 역순 [logGroupA2, logGroupA1]으로 batch-status TAKEN 완료
		// -> 대표 로그는 LOG_ID_ASC 정렬로 logGroupA1("아모디핀정"), groupName="혈압약" 유지
		// -> 수신자는 editorOn(본인), viewerOff(거부), revokedUser(회수), pendingUser(미수락) 모두 제외되고 owner, viewerOn 2명만 수신
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorOn.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d],
								  "status": "TAKEN"
								}
								""".formatted(logGroupA2, logGroupA1)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(2));

		ArgumentCaptor<PushSubscription> caseASubCaptor = ArgumentCaptor.forClass(PushSubscription.class);
		ArgumentCaptor<WebPushPayload> caseAPayloadCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(2)).send(caseASubCaptor.capture(), caseAPayloadCaptor.capture());

		assertThat(caseASubCaptor.getAllValues())
				.extracting(PushSubscription::getEndpoint)
				.containsExactlyInAnyOrder(
						"https://push.example.com/p08-alert-owner",
						"https://push.example.com/p08-alert-viewer-on"
				);

		WebPushPayload caseAPayload = caseAPayloadCaptor.getValue();
		assertThat(caseAPayload.title()).isEqualTo("복약 완료 알림");
		assertThat(caseAPayload.tag()).isEqualTo("intake-taken-group-" + logGroupA1);
		assertThat(caseAPayload.body()).isEqualTo("어머니님의 [아모디핀정 외 1건] 복약을 이편집수신님이 완료 기록했습니다.");
		assertThat(caseAPayload.url()).isEqualTo("/profiles/" + motherProfileId + "/intake-logs");
		assertThat(caseAPayload.data())
				.containsEntry("type", "CAREGIVER_TAKEN_ALERT")
				.containsEntry("profileId", motherProfileId)
				.containsEntry("intakeLogId", logGroupA1)
				.containsEntry("intakeLogIds", List.of(logGroupA1, logGroupA2))
				.containsEntry("count", 2)
				.containsEntry("groupName", "혈압약")
				.containsEntry("checkedByUserName", "이편집수신");

		// 케이스 B: 이미 TAKEN인 동일 2건을 owner가 다시 batch-status TAKEN 호출 (updatedCount=0, skippedCount=2)
		// -> 신규 TAKEN 전이 항목이 없으므로 Web Push가 절대 발송되지 않아야 함
		reset(webPushSender);
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d],
								  "status": "TAKEN"
								}
								""".formatted(logGroupA1, logGroupA2)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(0))
				.andExpect(jsonPath("$.data.skippedCount").value(2));

		verifyNoInteractions(webPushSender);

		// 케이스 C: 이종 그룹/미분류 혼합 2건([logUngrouped("오메가3", null), logGroupB("메트포르민정", "당뇨약")])을 owner가 일괄 TAKEN
		// -> 공통 그룹이 아니므로 data.groupName == null, 대표는 logGroupB, 수신자는 owner(본인) 제외 editorOn + viewerOn 2명
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "logIds": [%d, %d],
								  "status": "TAKEN"
								}
								""".formatted(logUngrouped, logGroupB)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(2));

		ArgumentCaptor<PushSubscription> caseCSubCaptor = ArgumentCaptor.forClass(PushSubscription.class);
		ArgumentCaptor<WebPushPayload> caseCPayloadCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(2)).send(caseCSubCaptor.capture(), caseCPayloadCaptor.capture());

		assertThat(caseCSubCaptor.getAllValues())
				.extracting(PushSubscription::getEndpoint)
				.containsExactlyInAnyOrder(
						"https://push.example.com/p08-alert-editor-on",
						"https://push.example.com/p08-alert-viewer-on"
				);

		WebPushPayload caseCPayload = caseCPayloadCaptor.getValue();
		assertThat(caseCPayload.tag()).isEqualTo("intake-taken-group-" + logGroupB);
		assertThat(caseCPayload.body()).isEqualTo("어머니님의 [메트포르민정 외 1건] 복약을 김본인소유님이 완료 기록했습니다.");
		JsonNode caseCJson = jsonMapper.readTree(jsonMapper.writeValueAsString(caseCPayload));
		assertThat(caseCJson.path("data").path("intakeLogId").asLong()).isEqualTo(logGroupB);
		assertThat(caseCJson.path("data").path("count").asInt()).isEqualTo(2);
		assertThat(caseCJson.path("data").has("groupName")).isTrue();
		assertThat(caseCJson.path("data").get("groupName").isNull()).isTrue();
		assertThat(caseCJson.path("data").path("checkedByUserName").asString()).isEqualTo("김본인소유");

		// 케이스 D: 미분류 약물(logUngrouped)을 PENDING 롤백 후 단건 TAKEN 전이 시 그룹 접두어 없는 "[오메가3]" 포맷 검증
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, logUngrouped)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\": \"PENDING\"}"))
				.andExpect(status().isOk());

		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", motherProfileId, logUngrouped)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorOn.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\": \"TAKEN\"}"))
				.andExpect(status().isOk());

		ArgumentCaptor<WebPushPayload> caseDPayloadCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(2)).send(any(PushSubscription.class), caseDPayloadCaptor.capture());

		WebPushPayload caseDPayload = caseDPayloadCaptor.getValue();
		assertThat(caseDPayload.tag()).isEqualTo("intake-taken-" + logUngrouped);
		assertThat(caseDPayload.body()).isEqualTo("어머니님의 [오메가3] 복약을 이편집수신님이 완료 기록했습니다.");
		assertThat(caseDPayload.data())
				.containsEntry("type", "CAREGIVER_TAKEN_ALERT")
				.containsEntry("intakeLogId", logUngrouped)
				.containsEntry("intakeLogIds", List.of(logUngrouped))
				.containsEntry("count", 1)
				.containsEntry("groupName", null)
				.containsEntry("checkedByUserName", "이편집수신");
	}

	private SignupInfo signupAndGetInfo(String email, String name) throws Exception {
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
		Cookie refreshCookie = result.getResponse()
				.getCookie(RefreshTokenCookieProvider.REFRESH_TOKEN_COOKIE_NAME);
		assertThat(refreshCookie).isNotNull();
		return new SignupInfo(
				readLong(result, "$.data.userId"),
				readLong(result, "$.data.defaultProfileId"),
				readString(result, "$.data.accessToken"),
				refreshCookie
		);
	}

	private Long createSubProfile(String accessToken, String name, String relationship) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "%s",
								  "relationship": "%s"
								}
								""".formatted(name, relationship)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.profileId");
	}

	private Long inviteAndAccept(
			String ownerToken,
			String caregiverToken,
			Long profileId,
			String shareRole,
			boolean receiveMissedAlert
	) throws Exception {
		MvcResult inviteResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "%s",
								  "receiveMissedAlert": %s,
								  "validHours": 24
								}
								""".formatted(shareRole, receiveMissedAlert)))
				.andExpect(status().isCreated())
				.andReturn();

		String inviteCode = readString(inviteResult, "$.data.inviteCode");
		Long shareId = readLong(inviteResult, "$.data.shareId");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"inviteCode\": \"%s\"}".formatted(inviteCode)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACCEPTED"));

		return shareId;
	}

	private void registerPushSubscription(String accessToken, String endpoint) throws Exception {
		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "%s",
								  "p256dh": "p256dh-test",
								  "auth": "auth-test",
								  "userAgent": "JUnit-Phase08-QA"
								}
								""".formatted(endpoint)))
				.andExpect(status().isCreated());
	}

	private Long createMedication(
			String accessToken,
			Long profileId,
			String displayName,
			String groupName,
			double remainingQuantity,
			double dosageAmount
	) throws Exception {
		String groupJson = groupName != null ? "\"" + groupName + "\"" : "null";
		MvcResult result = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "%s",
								  "groupName": %s,
								  "dosageAmount": %s,
								  "dosageUnit": "TABLET",
								  "totalQuantity": %s,
								  "remainingQuantity": %s
								}
								""".formatted(displayName, groupJson, dosageAmount, remainingQuantity, remainingQuantity)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.medicationId");
	}

	private void createTimeSlotSchedule(
			String accessToken,
			Long profileId,
			Long medicationId,
			String timeSlot,
			LocalDate startDate
	) throws Exception {
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "%s",
								  "mealTiming": "AFTER_MEAL",
								  "startDate": "%s",
								  "alarmEnabled": true
								}
								""".formatted(medicationId, timeSlot, startDate)))
				.andExpect(status().isCreated());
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

	private record SignupInfo(Long userId, Long selfProfileId, String accessToken, Cookie refreshCookie) {
	}
}
