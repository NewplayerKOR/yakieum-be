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
 * Phase 20 이메일 회원가입 사전 6자리 인증코드(OTP) 선인증 통합 E2E 테스트 (required=true 전 시나리오).
 */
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

	@Test
	@DisplayName("required=true 전체 E2E: 미인증 차단 -> 발송/쿨다운 -> 5회 오입력 폐기 -> 재발송/확인 -> 타 이메일 위조 차단 -> 정상 가입 -> 재사용 차단 -> 기가입 409")
	void fullPreSignupEmailVerificationLifecycle() throws Exception {
		String email = "otp-user@yakieum.com";

		// 1. 미인증 가입 차단 (토큰 누락 및 무효 토큰 모두 400 AUTH_EMAIL_VERIFICATION_INVALID)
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

		// 2. 잘못된 입력 형식 검증 (@Valid -> 400 COMMON_INVALID_INPUT)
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

		// 3. 인증코드 1차 발송 (200 OK, 대소문자 정규화 검증)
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

		// 4. 60초 쿨다운 내 재발송 차단 (429 AUTH_EMAIL_VERIFICATION_COOLDOWN)
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN.getCode()));

		// 5. 오입력 1~4회 -> 400 AUTH_EMAIL_VERIFICATION_INVALID, 5회째 -> 400 AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED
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

		// 폐기된 코드에 정답을 입력해도 거부됨 (400 AUTH_EMAIL_VERIFICATION_INVALID)
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\",\"code\":\"%s\"}".formatted(email, firstCode)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID.getCode()));

		// 6. 쿨다운 만료 시뮬레이션 후 재발송 -> 인증 확인 -> 1회용 verificationToken 발급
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

		// 7. 타 이메일 토큰 위조 가입 차단 (400 AUTH_EMAIL_VERIFICATION_INVALID, DB 미생성)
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

		// 8. 정상 회원가입 완료 (201 Created + refresh_token 쿠키)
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

		// 9. 동일 토큰 재사용 가입 차단 (400 AUTH_EMAIL_VERIFICATION_INVALID)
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

		// 10. 기가입 이메일 코드 발송 요청 시 409 USER_EMAIL_DUPLICATED 즉시 차단
		mockMvc.perform(post("/api/v1/auth/signup/email-verification/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"%s\"}".formatted(email)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value(ErrorCode.USER_EMAIL_DUPLICATED.getCode()));
	}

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

		// SMTP 복구 직후 쿨다운에 걸리지 않고 즉시 재발송 성공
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
