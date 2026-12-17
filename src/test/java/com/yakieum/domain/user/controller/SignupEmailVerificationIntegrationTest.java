package com.yakieum.domain.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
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
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.repository.RedisSignupEmailVerificationRepository;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.domain.user.service.SignupVerificationMailSender;
import com.yakieum.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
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
import org.springframework.mail.MailSendException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 정책(required=true)의 전체 생애주기와
 * SMTP 장애 보상 롤백 및 일일 발송 상한 시나리오를 검증하는 엔드투엔드 통합 테스트 클래스이다.
 */
// 이메일 선인증을 강제하되, 일일 발송 상한(10회) 등 도메인 제한 정책을 독립 검증하기 위해 HTTP Rate Limit 필터는 비활성화한다.
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"yakieum.email-verification.required=true",
		"yakieum.email-verification.code-ttl-seconds=300",
		"yakieum.email-verification.token-ttl-seconds=900",
		"yakieum.email-verification.resend-cooldown-seconds=60",
		"yakieum.email-verification.max-verify-attempts=5",
		"yakieum.email-verification.daily-send-limit=10",
		"yakieum.rate-limit.enabled=false"
})
class SignupEmailVerificationIntegrationTest {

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

	// 외부 Redis·SMTP 서버 없이 OTP 해시, 쿨다운, 일일 카운터, 1회용 토큰 원자적 소비(getAndDelete)와 발송 실패를 재현한다.
	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	@MockitoBean
	private SignupVerificationMailSender signupVerificationMailSender;

	private MockMvc mockMvc;
	private final Map<String, String> redisKvStore = new ConcurrentHashMap<>();
	private final Map<String, Map<Object, Object>> redisHashStore = new ConcurrentHashMap<>();
	private final AtomicReference<String> lastSentCode = new AtomicReference<>();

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

		redisKvStore.clear();
		redisHashStore.clear();
		lastSentCode.set(null);

		reset(refreshTokenRepository, stringRedisTemplate, signupVerificationMailSender);

		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
		when(stringRedisTemplate.opsForHash()).thenReturn(hashOps);

		when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			String value = inv.getArgument(1);
			return redisKvStore.putIfAbsent(key, value) == null;
		});
		doAnswer(inv -> {
			redisKvStore.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOps).set(anyString(), anyString(), any(Duration.class));
		when(valueOps.get(anyString())).thenAnswer(inv -> redisKvStore.get(inv.getArgument(0)));
		when(valueOps.getAndDelete(anyString())).thenAnswer(inv -> redisKvStore.remove(inv.getArgument(0)));
		when(valueOps.increment(anyString())).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			String next = redisKvStore.compute(key, (k, v) -> String.valueOf(v == null ? 1L : Long.parseLong(v) + 1L));
			return Long.parseLong(next);
		});
		when(valueOps.decrement(anyString())).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			String next = redisKvStore.compute(key, (k, v) -> String.valueOf(v == null ? -1L : Long.parseLong(v) - 1L));
			return Long.parseLong(next);
		});

		doAnswer(inv -> {
			String key = inv.getArgument(0);
			Map<Object, Object> entries = inv.getArgument(1);
			redisHashStore.put(key, new ConcurrentHashMap<>(entries));
			return null;
		}).when(hashOps).putAll(anyString(), anyMap());
		when(hashOps.entries(anyString())).thenAnswer(inv -> {
			Map<Object, Object> map = redisHashStore.get(inv.getArgument(0));
			return map == null ? Map.of() : new HashMap<>(map);
		});
		when(hashOps.increment(anyString(), any(), anyLong())).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			Object field = inv.getArgument(1);
			long delta = inv.getArgument(2);
			Map<Object, Object> map = redisHashStore.computeIfAbsent(key, ignored -> new ConcurrentHashMap<>());
			Object prev = map.get(field);
			long updated = (prev == null ? 0L : Long.parseLong(prev.toString())) + delta;
			map.put(field, String.valueOf(updated));
			return updated;
		});

		when(stringRedisTemplate.delete(anyString())).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			boolean removedKv = redisKvStore.remove(key) != null;
			boolean removedHash = redisHashStore.remove(key) != null;
			return removedKv || removedHash;
		});
		when(stringRedisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);
		when(stringRedisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(290L);

		doAnswer(inv -> {
			lastSentCode.set(inv.getArgument(1));
			return null;
		}).when(signupVerificationMailSender).sendVerificationCodeMail(anyString(), anyString(), anyLong());
	}

	/**
	 * 미인증 차단, 입력 형식 검증, 대소문자 정규화, 60초 쿨다운, 5회 오입력 폐기, 타 이메일 토큰 위조 차단,
	 * 정상 가입 후 1회용 토큰 재사용 차단, 기가입 409 거절까지 사전 이메일 인증 전체 보안 흐름을 검증한다.
	 */
	@Test
	@DisplayName("required=true 전체 E2E: 미인증 차단 -> 발송/쿨다운 -> 5회 오입력 폐기 -> 재발송/확인 -> 타 이메일 위조 차단 -> 정상 가입 -> 재사용 차단 -> 기가입 409")
	void fullPreSignupEmailVerificationLifecycle() throws Exception {
		String email = "otp-user@yakieum.com";

		// 1단계: 인증 토큰이 없는 가입 요청을 400 AUTH_EMAIL_VERIFICATION_INVALID로 차단한다.
		mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "Password123!",
								  "name": "인증회원"
								}
								""".formatted(email)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()));
		assertThat(userRepository.count()).isZero();

		// 2단계: 잘못된 이메일 및 6자리 숫자가 아닌 인증코드 요청을 @Valid로 400 차단한다.
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"not-an-email\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\",\"code\":\"12ab\"}".formatted(email)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 3단계: 대소문자가 섞인 이메일을 소문자로 정규화해 6자리 인증코드를 발송한다.
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"OTP-User@Yakieum.com\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.email").value(email))
				.andExpect(jsonPath("$.data.expiresInSeconds").value(300))
				.andExpect(jsonPath("$.data.resendCooldownSeconds").value(60));

		String firstCode = lastSentCode.get();
		assertThat(firstCode).matches("^[0-9]{6}$");

		// 4단계: 60초 재발송 쿨다운 내 중복 발송 요청을 429 AUTH_EMAIL_VERIFICATION_COOLDOWN으로 차단한다.
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN.getCode()));

		// 5단계: 1~4회 오입력은 INVALID, 5회째 오입력은 ATTEMPTS_EXCEEDED를 반환하고 코드를 즉시 폐기한다.
		String wrongCode = "000000".equals(firstCode) ? "999999" : "000000";
		for (int attempt = 1; attempt <= 4; attempt++) {
			mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(email, wrongCode)))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()));
		}

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(email, wrongCode)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED.getCode()));

		// 시도 횟수 초과로 이미 폐기된 코드는 정답을 입력해도 400으로 거부한다.
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(email, firstCode)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()));

		// 6단계: 쿨다운 만료 후 재발송한 새 코드를 검증해 1회용 verificationToken을 발급받는다.
		redisKvStore.remove(RedisSignupEmailVerificationRepository.buildCooldownKey(email));

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isOk());

		String secondCode = lastSentCode.get();
		MvcResult confirmResult = mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(email, secondCode)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.email").value(email))
				.andExpect(jsonPath("$.data.verificationToken").isNotEmpty())
				.andExpect(jsonPath("$.data.expiresInSeconds").value(900))
				.andReturn();

		String verificationToken = JsonPath.read(
				confirmResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.verificationToken"
		);

		// 7단계: 발급 대상과 다른 이메일로 토큰을 위조해 가입하려 하면 400 차단하고 회원을 생성하지 않는다.
		mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "attacker@yakieum.com",
								  "password": "Password123!",
								  "name": "위조시도",
								  "emailVerificationToken": "%s"
								}
								""".formatted(verificationToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()));
		assertThat(userRepository.count()).isZero();

		// 8단계: 본인 이메일과 유효 토큰으로 정상 회원가입(201 Created)과 refresh_token 쿠키 발급을 검증한다.
		mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "Password123!",
								  "name": "인증회원",
								  "emailVerificationToken": "%s"
								}
								""".formatted(email, verificationToken)))
				.andExpect(status().isCreated())
				.andExpect(header().exists(HttpHeaders.SET_COOKIE))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.email").value(email))
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty());
		assertThat(userRepository.existsByEmail(email)).isTrue();

		// 9단계: 이미 소비된 1회용 verificationToken을 재사용하면 400으로 차단한다.
		mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "Password123!",
								  "name": "재사용시도",
								  "emailVerificationToken": "%s"
								}
								""".formatted(email, verificationToken)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()));

		// 10단계: 이미 가입된 이메일로 인증코드 발송을 요청하면 409 USER_EMAIL_DUPLICATED로 차단한다.
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_EMAIL_DUPLICATED.getCode()));
	}

	/**
	 * SMTP 발송 실패 시 선기록한 Redis 인증코드·쿨다운·일일 카운터를 보상 롤백해
	 * 502 응답 직후에도 사용자가 쿨다운에 묶이지 않고 재발송할 수 있는지 검증한다.
	 */
	@Test
	@DisplayName("SMTP 발송 장애 시 Redis 코드·쿨다운·일일 카운터를 즉시 롤백하고 502 AUTH_EMAIL_SEND_FAILED 반환 후 재시도가 가능하다")
	void smtpFailureRollsBackStateAndAllowsRetry() throws Exception {
		String email = "smtp-err@yakieum.com";
		doThrow(new MailSendException("SMTP unavailable"))
				.when(signupVerificationMailSender).sendVerificationCodeMail(anyString(), anyString(), anyLong());

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_SEND_FAILED.getCode()));

		assertThat(redisHashStore).doesNotContainKey(RedisSignupEmailVerificationRepository.buildCodeKey(email));
		assertThat(redisKvStore).doesNotContainKey(RedisSignupEmailVerificationRepository.buildCooldownKey(email));

		// SMTP 복구 직후 쿨다운 키가 남아 있지 않아 즉시 재발송에 성공한다.
		doAnswer(inv -> {
			lastSentCode.set(inv.getArgument(1));
			return null;
		}).when(signupVerificationMailSender).sendVerificationCodeMail(anyString(), anyString(), anyLong());

		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.email").value(email));
	}

	/**
	 * 쿨다운을 통과하더라도 동일 이메일의 일일 발송 상한(10회)을 초과하는 11회차 요청이
	 * 429로 차단되어 메일 남용을 방지하는지 검증한다.
	 */
	@Test
	@DisplayName("동일 이메일 일일 10회 발송 상한 초과 시 11회차부터 429 AUTH_EMAIL_VERIFICATION_COOLDOWN으로 차단된다")
	void dailySendLimitBlocksEleventhRequest() throws Exception {
		String email = "daily-cap@yakieum.com";

		for (int i = 1; i <= 10; i++) {
			redisKvStore.remove(RedisSignupEmailVerificationRepository.buildCooldownKey(email));
			mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"email\":\"%s\"}".formatted(email)))
					.andExpect(status().isOk());
		}

		redisKvStore.remove(RedisSignupEmailVerificationRepository.buildCooldownKey(email));
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN.getCode()));
	}
}
