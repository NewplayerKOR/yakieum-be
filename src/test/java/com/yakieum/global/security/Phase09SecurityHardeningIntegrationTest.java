package com.yakieum.global.security;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient.MfdsSearchResult;
import com.yakieum.domain.drug.client.MfdsPermitClient;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P09-DEV-05 보안 하드닝 통합 테스트 클래스이다.
 * 1) 환경변수 기반 CORS 프리플라이트(OPTIONS) 및 Access-Control-Allow-Credentials 정책을 검증한다.
 * 2) 로그아웃·비밀번호 변경·회원탈퇴 직후 기존 Access Token 즉시 401 차단 및 재로그인 새 토큰 허용을 검증한다.
 * 3) 로그인·회원가입·의약품 검색·테스트 푸시·이미지 업로드·이메일 인증 7개 엔드포인트의 Rate Limiting(429) 정책을 검증한다.
 */
// 테스트 실행 중 429 한도 초과를 짧고 결정적으로 재현하기 위해 보호 대상 7개 경로의 상한을 모두 2회/60초로 축소 고정한다.
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"yakieum.cors.allowed-origins=http://localhost:3000,https://app.yakieum.com",
		"yakieum.cors.max-age-seconds=3600",
		"yakieum.rate-limit.enabled=true",
		"yakieum.rate-limit.login-max-requests=2",
		"yakieum.rate-limit.login-window-seconds=60",
		"yakieum.rate-limit.signup-max-requests=2",
		"yakieum.rate-limit.signup-window-seconds=60",
		"yakieum.rate-limit.drug-search-max-requests=2",
		"yakieum.rate-limit.drug-search-window-seconds=60",
		"yakieum.rate-limit.notification-test-max-requests=2",
		"yakieum.rate-limit.notification-test-window-seconds=60",
		"yakieum.rate-limit.profile-image-max-requests=2",
		"yakieum.rate-limit.profile-image-window-seconds=60",
		"yakieum.rate-limit.email-verification-request-max-requests=2",
		"yakieum.rate-limit.email-verification-request-window-seconds=60",
		"yakieum.rate-limit.email-verification-confirm-max-requests=2",
		"yakieum.rate-limit.email-verification-confirm-window-seconds=60"
})
class Phase09SecurityHardeningIntegrationTest {

	@Autowired
	private WebApplicationContext context;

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
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private DrugCacheRepository drugCacheRepository;

	// 외부 Redis·식약처 OpenAPI 의존성을 격리하고, 인메모리 맵으로 토큰 무효화·이메일 인증 해시·Rate Limit 카운터를 재현한다.
	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	@MockitoBean
	private MfdsPermitClient mfdsPermitClient;

	@MockitoBean
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	private MockMvc mockMvc;
	private final Map<Long, String> refreshStore = new ConcurrentHashMap<>();
	private final Map<String, String> redisKvStore = new ConcurrentHashMap<>();
	private final Map<String, AtomicLong> redisCounterStore = new ConcurrentHashMap<>();
	private final Map<String, Map<Object, Object>> redisHashStore = new ConcurrentHashMap<>();

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();

		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
		drugCacheRepository.deleteAllInBatch();

		refreshStore.clear();
		redisKvStore.clear();
		redisCounterStore.clear();
		redisHashStore.clear();

		reset(refreshTokenRepository, stringRedisTemplate, mfdsPermitClient, mfdsEasyDrugClient);

		doAnswer(inv -> {
			refreshStore.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());
		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(inv -> Optional.ofNullable(refreshStore.get(inv.getArgument(0))));
		doAnswer(inv -> {
			refreshStore.remove(inv.getArgument(0));
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
		when(stringRedisTemplate.opsForHash()).thenReturn(hashOps);

		doAnswer(inv -> {
			redisKvStore.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOps).set(anyString(), anyString(), any(Duration.class));

		when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv ->
				redisKvStore.putIfAbsent(inv.getArgument(0), inv.getArgument(1)) == null);

		when(valueOps.get(anyString())).thenAnswer(inv -> redisKvStore.get(inv.getArgument(0)));

		when(valueOps.increment(anyString())).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			return redisCounterStore.computeIfAbsent(key, ignored -> new AtomicLong(0L)).incrementAndGet();
		});
		doAnswer(inv -> {
			redisHashStore.put(inv.getArgument(0), new ConcurrentHashMap<>(inv.getArgument(1)));
			return null;
		}).when(hashOps).putAll(anyString(), anyMap());
		when(hashOps.entries(anyString())).thenAnswer(inv -> {
			Map<Object, Object> entries = redisHashStore.get(inv.getArgument(0));
			return entries == null ? Map.of() : entries;
		});
		when(stringRedisTemplate.delete(anyString())).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			return redisKvStore.remove(key) != null || redisHashStore.remove(key) != null;
		});
		when(stringRedisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);
		when(stringRedisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(55L);

		when(mfdsPermitClient.searchPermitList(any(), any(), anyInt(), anyInt()))
				.thenReturn(new MfdsPageResult<>(0, List.of()));
		when(mfdsEasyDrugClient.searchByItemName(anyString(), anyInt(), anyInt()))
				.thenReturn(new MfdsSearchResult(0, List.of()));
	}

	/**
	 * 허용 목록에 등록된 Origin에는 자격 증명 포함 CORS 응답을 반환하고, 미등록 Origin은 403으로 거부하는지 검증한다.
	 */
	@Test
	@DisplayName("CORS 프리플라이트(OPTIONS) 시 허용된 Origin에 Access-Control-Allow-Credentials=true와 허용 메서드/헤더를 반환하고 비허용 Origin은 거부한다")
	void corsPreflightAllowsConfiguredOriginsAndRejectsUnknownOrigin() throws Exception {
		mockMvc.perform(options("/api/v1/users/me")
						.header(HttpHeaders.ORIGIN, "https://app.yakieum.com")
						.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
						.header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type"))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://app.yakieum.com"))
				.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
				.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("PATCH")))
				.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsString("Authorization")));

		mockMvc.perform(options("/api/v1/users/me")
						.header(HttpHeaders.ORIGIN, "https://evil.example.com")
						.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
				.andExpect(status().isForbidden())
				.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
	}

	/**
	 * 로그아웃 시 user:token-valid-after 기준 시각이 기록되어 구 Access Token이 즉시 무효화되고
	 * 재로그인으로 발급된 새 토큰만 허용되는지 검증한다.
	 */
	@Test
	@DisplayName("로그아웃 직후 기존 Access Token은 즉시 401 차단되고, 재로그인한 새 Access Token은 정상 통과한다")
	void logoutImmediatelyRevokesOldAccessTokenWhileNewLoginSucceeds() throws Exception {
		String oldAccessToken = signupAndGetAccessToken("logout-sec@yakieum.com", "Password123!", "10.0.0.1");

		// 로그아웃 전 정상 접근을 확인한다.
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldAccessToken))
				.andExpect(status().isOk());

		// 로그아웃을 수행해 Redis에 user:token-valid-after:{userId} 무효화 기준 시각을 기록한다.
		mockMvc.perform(post("/api/v1/auth/logout")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldAccessToken))
				.andExpect(status().isOk());

		// 무효화 이전 발급된 Access Token은 남은 만료 시간과 무관하게 즉시 401로 차단된다.
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + oldAccessToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

		// 재로그인 후 새로 발급된 Access Token은 정상 통과한다.
		String newAccessToken = loginAndGetAccessToken("logout-sec@yakieum.com", "Password123!", "10.0.0.2");
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccessToken))
				.andExpect(status().isOk());
	}

	/**
	 * 비밀번호 변경과 회원탈퇴가 DB 커밋 직후(AFTER_COMMIT) 토큰 무효화를 반영해 기존 세션 탈취를 차단하는지 검증한다.
	 */
	@Test
	@DisplayName("비밀번호 변경 및 회원탈퇴 직후 기존 Access Token은 AFTER_COMMIT 무효화로 즉시 401 차단된다")
	void passwordChangeAndWithdrawalImmediatelyRevokeOldAccessToken() throws Exception {
		String accessToken = signupAndGetAccessToken("pw-sec@yakieum.com", "OldPassword123!", "10.0.1.1");

		// 1단계: 비밀번호 변경 커밋 직후 AFTER_COMMIT 리스너가 무효화 기준 시각을 기록하는지 확인한다.
		mockMvc.perform(patch("/api/v1/users/me/password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "OldPassword123!",
								  "newPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk());

		// 비밀번호 변경 전 발급된 Access Token은 즉시 401로 차단된다.
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));

		// 2단계: 새 비밀번호로 재로그인한 뒤 회원탈퇴하면 직후 기존 Access Token이 즉시 401로 차단된다.
		String refreshedToken = loginAndGetAccessToken("pw-sec@yakieum.com", "NewPassword456!", "10.0.1.2");
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshedToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "NewPassword456!"
								}
								"""))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + refreshedToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("AUTH_UNAUTHORIZED"));
	}

	/**
	 * IP 기준(비인증) 및 userId 기준(인증, IP 변경 우회 방어) 7개 민감 엔드포인트의 Rate Limiting(429)과
	 * Retry-After·잔여 한도 헤더 응답 계약을 검증한다.
	 */
	@Test
	@DisplayName("/api/v1/auth/login, /api/v1/auth/signup, /api/v1/drugs/search가 한도를 초과하면 429 Too Many Requests와 Retry-After 헤더를 반환한다")
	void rateLimitReturns429ForLoginSignupAndDrugSearch() throws Exception {
		// 1단계: /api/v1/auth/signup의 IP 기준 한도(2회) 초과 시 429 응답을 검증한다.
		String signupIp = "10.10.0.1";
		signupAndGetAccessToken("rl-signup-1@yakieum.com", "Password123!", signupIp);
		signupAndGetAccessToken("rl-signup-2@yakieum.com", "Password123!", signupIp);

		mockMvc.perform(post("/api/v1/auth/signup")
						.header("X-Forwarded-For", signupIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "rl-signup-3@yakieum.com",
								  "password": "Password123!",
								  "name": "초과회원"
								}
								"""))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"))
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));

		// 2단계: /api/v1/auth/login의 IP 기준 한도(2회) 초과 시 429 응답을 검증한다.
		String loginIp = "10.10.0.2";
		String token = loginAndGetAccessToken("rl-signup-1@yakieum.com", "Password123!", loginIp);
		loginAndGetAccessToken("rl-signup-1@yakieum.com", "Password123!", loginIp);

		mockMvc.perform(post("/api/v1/auth/login")
						.header("X-Forwarded-For", loginIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "rl-signup-1@yakieum.com",
								  "password": "Password123!"
								}
								"""))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));

		// 3단계: /api/v1/drugs/search는 인증 계정 userId 기준으로 집계해 IP가 바뀌어도 3회차부터 429로 차단한다.
		mockMvc.perform(get("/api/v1/drugs/search")
						.param("keyword", "타이레놀")
						.header("X-Forwarded-For", "10.20.0.1")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "1"));

		mockMvc.perform(get("/api/v1/drugs/search")
						.param("keyword", "타이레놀")
						.header("X-Forwarded-For", "10.20.0.2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"));

		mockMvc.perform(get("/api/v1/drugs/search")
						.param("keyword", "타이레놀")
						.header("X-Forwarded-For", "10.20.0.3")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));

		// 4단계: /api/v1/notifications/test는 인증 계정 userId 기준으로 집계해 IP 변경 우회를 429로 차단한다.
		mockMvc.perform(post("/api/v1/notifications/test")
						.header("X-Forwarded-For", "10.30.0.1")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "1"));

		mockMvc.perform(post("/api/v1/notifications/test")
						.header("X-Forwarded-For", "10.30.0.2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"));

		mockMvc.perform(post("/api/v1/notifications/test")
						.header("X-Forwarded-For", "10.30.0.3")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));

		// 5단계: POST /api/v1/profiles/{profileId}/image의 인증 계정 userId 기준 한도(2회) 초과를 검증한다.
		MvcResult profilesResult = mockMvc.perform(get("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andReturn();
		Number profileIdNumber = JsonPath.read(
				profilesResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data[0].profileId"
		);
		long profileId = profileIdNumber.longValue();
		byte[] samplePng = createTinyPngBytes();

		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(new MockMultipartFile("file", "avatar1.png", MediaType.IMAGE_PNG_VALUE, samplePng))
						.header("X-Forwarded-For", "10.40.0.1")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "1"));

		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(new MockMultipartFile("file", "avatar2.png", MediaType.IMAGE_PNG_VALUE, samplePng))
						.header("X-Forwarded-For", "10.40.0.2")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"));

		mockMvc.perform(multipart("/api/v1/profiles/" + profileId + "/image")
						.file(new MockMultipartFile("file", "avatar3.png", MediaType.IMAGE_PNG_VALUE, samplePng))
						.header("X-Forwarded-For", "10.40.0.3")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));

		// 6단계: POST /api/v1/auth/signup/email-verification/request의 IP 기준 한도(2회) 초과를 검증한다.
		String verifyReqIp = "10.50.0.1";
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.header("X-Forwarded-For", verifyReqIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"rl-verify-1@yakieum.com\"}"))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "1"));

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.header("X-Forwarded-For", verifyReqIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"rl-verify-2@yakieum.com\"}"))
				.andExpect(status().isOk())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"));

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.header("X-Forwarded-For", verifyReqIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"rl-verify-3@yakieum.com\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));

		// 7단계: POST /api/v1/auth/signup/email-verification/confirm의 IP 기준 한도(2회) 초과를 검증한다.
		String verifyConfirmIp = "10.50.0.2";
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.header("X-Forwarded-For", verifyConfirmIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"rl-confirm@yakieum.com\",\"code\":\"123456\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "1"));

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.header("X-Forwarded-For", verifyConfirmIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"rl-confirm@yakieum.com\",\"code\":\"123456\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"));

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.header("X-Forwarded-For", verifyConfirmIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"rl-confirm@yakieum.com\",\"code\":\"123456\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "55"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));
	}

	private byte[] createTinyPngBytes() throws Exception {
		BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream baos = new ByteArrayOutputStream();
		ImageIO.write(image, "png", baos);
		return baos.toByteArray();
	}

	private String signupAndGetAccessToken(String email, String password, String clientIp) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup")
						.header("X-Forwarded-For", clientIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "%s",
								  "name": "보안테스터"
								}
								""".formatted(email, password)))
				.andExpect(status().isCreated())
				.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.data.accessToken");
	}

	private String loginAndGetAccessToken(String email, String password, String clientIp) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
						.header("X-Forwarded-For", clientIp)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "%s"
								}
								""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn();
		return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.data.accessToken");
	}
}
