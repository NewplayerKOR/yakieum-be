package com.yakieum.domain.phase12;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.client.PillIdentificationClient;
import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.entity.DurContraindicatedTarget;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.client.PrescriptionOcrClient;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRefillLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.symptom.repository.SymptomLogRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.PasswordResetTokenRepository;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.domain.user.service.PasswordResetMailSender;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RateLimitFilter;
import com.yakieum.global.security.RedisRateLimiter;
import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import com.yakieum.global.security.TokenRevocationService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * TASK-P12-QA-01 독립 QA 통합 E2E 검증 테스트.
 *
 * <p>Phase 12(F9 식약처 낱알 식별 검색, F11 이메일 비밀번호 찾기·재설정, F5 처방전·약봉투 OCR 초안 생성)의
 * 경계값·캐시 Hit/Miss·외부 장애 502·계정 열거 방지(미가입/소셜)·토큰 1회성/구 세션 즉시 무효화·IP Rate Limit 헤더·
 * MIME/10MB 용량 검증·DUR 위험 충돌 자동 연동·RBAC(OWNER/EDITOR/VIEWER/PENDING/제3자)를 교차 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase12QaEndToEndVerificationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private MedicationRefillLogRepository medicationRefillLogRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PrnIntakeLogRepository prnIntakeLogRepository;

	@Autowired
	private SymptomLogRepository symptomLogRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private DrugCacheRepository drugCacheRepository;

	@Autowired
	private DrugDurCacheRepository drugDurCacheRepository;

	@MockitoBean
	private TokenRevocationService tokenRevocationService;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private PasswordResetTokenRepository passwordResetTokenRepository;

	@MockitoBean
	private RedisRateLimiter redisRateLimiter;

	@MockitoBean
	private DrugService drugService;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	@MockitoSpyBean
	private PillIdentificationClient pillIdentificationClient;

	@MockitoSpyBean
	private PasswordResetMailSender passwordResetMailSender;

	@MockitoSpyBean
	private PrescriptionOcrClient prescriptionOcrClient;

	private final Map<String, String> inMemoryPillCache = new ConcurrentHashMap<>();
	private final Map<String, Long> inMemoryResetTokens = new ConcurrentHashMap<>();
	private final Map<Long, Long> inMemoryRevokedAt = new ConcurrentHashMap<>();

	private User ownerUser;
	private User editorUser;
	private User viewerUser;
	private User pendingUser;
	private User strangerUser;
	private User socialUser;
	private Profile ownerProfile;

	private String ownerToken;
	private String editorToken;
	private String viewerToken;
	private String pendingToken;
	private String strangerToken;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		inMemoryPillCache.clear();
		inMemoryResetTokens.clear();
		inMemoryRevokedAt.clear();
		reset(pillIdentificationClient, passwordResetMailSender, prescriptionOcrClient);

		notificationLogRepository.deleteAll();
		pushSubscriptionRepository.deleteAll();
		symptomLogRepository.deleteAll();
		prnIntakeLogRepository.deleteAll();
		medicationRefillLogRepository.deleteAll();
		intakeLogRepository.deleteAll();
		intakeScheduleRepository.deleteAll();
		medicationRepository.deleteAll();
		profileShareRepository.deleteAll();
		profileRepository.deleteAll();
		userRepository.deleteAll();
		drugDurCacheRepository.deleteAll();
		drugCacheRepository.deleteAll();

		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
		lenient().when(valueOps.get(anyString())).thenAnswer(inv -> inMemoryPillCache.get((String) inv.getArgument(0)));
		lenient().doAnswer(inv -> {
			inMemoryPillCache.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOps).set(anyString(), anyString(), any(Duration.class));

		lenient().doAnswer(inv -> {
			Long userId = inv.getArgument(0);
			inMemoryRevokedAt.put(userId, jwtTokenProvider.nextTokenTimestampMillis());
			return null;
		}).when(tokenRevocationService).revokeAccessTokensBeforeNow(any(Long.class));

		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(Long.class), any(Long.class)))
				.thenAnswer(inv -> {
					Long userId = inv.getArgument(0);
					Long issuedAt = inv.getArgument(1);
					Long revokedAt = inMemoryRevokedAt.get(userId);
					return revokedAt != null && issuedAt <= revokedAt;
				});

		lenient().doAnswer(inv -> {
			String token = inv.getArgument(0);
			Long userId = inv.getArgument(1);
			inMemoryResetTokens.put(token, userId);
			return null;
		}).when(passwordResetTokenRepository).save(anyString(), any(Long.class), any(Duration.class));

		lenient().when(passwordResetTokenRepository.consumeUserId(anyString()))
				.thenAnswer(inv -> Optional.ofNullable(inMemoryResetTokens.remove((String) inv.getArgument(0))));

		lenient().when(redisRateLimiter.checkAndConsume(anyString(), anyInt(), any(Long.class)))
				.thenAnswer(inv -> new RateLimitDecision(true, ((Number) inv.getArgument(1)).longValue(), 4L, 0L));

		ownerUser = userRepository.save(User.builder()
				.email("p12-qa-owner@example.com")
				.passwordHash(passwordEncoder.encode("OwnerPass!123"))
				.name("QA오너")
				.authProvider(AuthProvider.LOCAL)
				.build());
		editorUser = userRepository.save(User.builder()
				.email("p12-qa-editor@example.com")
				.passwordHash(passwordEncoder.encode("EditorPass!123"))
				.name("QA에디터")
				.authProvider(AuthProvider.LOCAL)
				.build());
		viewerUser = userRepository.save(User.builder()
				.email("p12-qa-viewer@example.com")
				.passwordHash(passwordEncoder.encode("ViewerPass!123"))
				.name("QA뷰어")
				.authProvider(AuthProvider.LOCAL)
				.build());
		pendingUser = userRepository.save(User.builder()
				.email("p12-qa-pending@example.com")
				.passwordHash(passwordEncoder.encode("PendingPass!123"))
				.name("QA대기자")
				.authProvider(AuthProvider.LOCAL)
				.build());
		strangerUser = userRepository.save(User.builder()
				.email("p12-qa-stranger@example.com")
				.passwordHash(passwordEncoder.encode("StrangerPass!123"))
				.name("QA제3자")
				.authProvider(AuthProvider.LOCAL)
				.build());
		socialUser = userRepository.save(User.builder()
				.email("p12-qa-kakao@example.com")
				.name("QA카카오")
				.authProvider(AuthProvider.KAKAO)
				.providerId("kakao-qa-12345")
				.build());

		ownerProfile = profileRepository.save(Profile.builder()
				.ownerUser(ownerUser)
				.name("QA대상자")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.of(1988, 7, 15))
				.gender(Gender.FEMALE)
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(editorUser)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.inviteCode("P12QAED01")
				.inviteExpiresAt(OffsetDateTime.now().plusDays(1))
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(viewerUser)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.inviteCode("P12QAVW01")
				.inviteExpiresAt(OffsetDateTime.now().plusDays(1))
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(pendingUser)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.PENDING)
				.inviteCode("P12QAPD01")
				.inviteExpiresAt(OffsetDateTime.now().plusDays(1))
				.build());

		ownerToken = jwtTokenProvider.createAccessToken(ownerUser.getId(), ownerUser.getEmail());
		editorToken = jwtTokenProvider.createAccessToken(editorUser.getId(), editorUser.getEmail());
		viewerToken = jwtTokenProvider.createAccessToken(viewerUser.getId(), viewerUser.getEmail());
		pendingToken = jwtTokenProvider.createAccessToken(pendingUser.getId(), pendingUser.getEmail());
		strangerToken = jwtTokenProvider.createAccessToken(strangerUser.getId(), strangerUser.getEmail());
	}

	@Test
	@DisplayName("QA-E2E-1: F9 낱알 식별 인증 401, 공백/페이지 경계 400, 페이징 200, Redis 6시간 캐시 Hit, 외부 장애 502 검증")
	void qaPillIdentificationBoundaryCacheAndExternalFailure() throws Exception {
		// 1. 미인증 -> 401
		mockMvc.perform(get("/api/v1/drugs/identify").param("color", "하양"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 2. 공백 조건만 전달 -> 400
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("shape", "   ")
						.param("color", ""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 3. page=-1, size=0, size=51 경계 위반 -> 400
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", "하양")
						.param("page", "-1"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", "하양")
						.param("size", "0"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", "하양")
						.param("size", "51"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 4. size=50 최대 경계 + 페이징 검증 (Mock 샘플 중 color=하양 3건)
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", "하양")
						.param("page", "0")
						.param("size", "50"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.size").value(50))
				.andExpect(jsonPath("$.data.totalElements").value(3))
				.andExpect(jsonPath("$.data.hasNext").value(false));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", "하양")
						.param("page", "0")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content.length()").value(2))
				.andExpect(jsonPath("$.data.totalElements").value(3))
				.andExpect(jsonPath("$.data.totalPages").value(2))
				.andExpect(jsonPath("$.data.hasNext").value(true));

		// 5. 정규화 동일 키(" 하양 ") 재조회 시 Redis 캐시 Hit -> 클라이언트 추가 호출 0회
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", " 하양 ")
						.param("page", "0")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content.length()").value(2));

		verify(pillIdentificationClient, times(1)).identify(null, "하양", null, null, 0, 2);
		assertThat(inMemoryPillCache).containsKey("drug:identify:_:하양:_:_:0:2");

		// 6. 2페이지 조회 (나머지 1건, hasNext=false)
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("color", "하양")
						.param("page", "1")
						.param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.hasNext").value(false));

		// 7. 외부 식약처 장애 시 502 DRUG_EXTERNAL_API_ERROR
		doThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR))
				.when(pillIdentificationClient)
				.identify("원형", null, "OUTAGE", null, 0, 20);

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("shape", "원형")
						.param("printFront", "OUTAGE"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value(ErrorCode.DRUG_EXTERNAL_API_ERROR.getCode()));
	}

	@Test
	@DisplayName("QA-E2E-2: F11 이메일 비밀번호 재설정(형식 400, 미가입·소셜 계정 열거 방지, 짧은 비밀번호 미소비, 세션 무효화, 429 헤더)")
	void qaPasswordResetSecuritySocialEnumerationAndRateLimitHeaders() throws Exception {
		// 1. 잘못된 이메일 형식 -> 400
		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"not-an-email\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 2. 미가입 이메일 및 소셜 전용(KAKAO) 계정 -> 동일 200 OK, 토큰 미발급, 메일 미발송
		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"unknown-user@example.com\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"" + socialUser.getEmail() + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		assertThat(inMemoryResetTokens).isEmpty();
		verify(passwordResetMailSender, times(0)).sendPasswordResetMail(anyString(), anyString(), anyString(), any(Long.class));

		// 3. 대소문자 혼용 LOCAL 이메일 요청 -> 정상 토큰 발급 및 메일 1회 발송
		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"P12-QA-OWNER@EXAMPLE.COM\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		assertThat(inMemoryResetTokens).hasSize(1);
		verify(passwordResetMailSender, times(1))
				.sendPasswordResetMail(eq("p12-qa-owner@example.com"), eq("QA오너"), anyString(), eq(15L));
		String issuedToken = inMemoryResetTokens.keySet().iterator().next();

		// 4. confirm 입력값 위반(8자 미만 비밀번호) -> 400 COMMON_INVALID_INPUT, 토큰은 미소비 유지
		mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + issuedToken + "\",\"newPassword\":\"short\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));
		assertThat(inMemoryResetTokens).containsKey(issuedToken);

		// 5. 유효 토큰으로 재설정 확정 -> 200 OK
		mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + issuedToken + "\",\"newPassword\":\"NewStrongPass!456\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		// 6. 동일 토큰 재사용 -> 400 AUTH_PASSWORD_RESET_TOKEN_INVALID
		mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + issuedToken + "\",\"newPassword\":\"AnotherPass!789\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID.getCode()));

		// 7. 재설정 전 발급된 Access Token 즉시 401 무효화
		mockMvc.perform(get("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 8. 기존 비밀번호 로그인 실패 401 / 새 비밀번호 로그인 성공 200
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"p12-qa-owner@example.com\",\"password\":\"OwnerPass!123\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_INVALID_CREDENTIALS.getCode()));

		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"p12-qa-owner@example.com\",\"password\":\"NewStrongPass!456\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty());

		// 9. IP별 Rate Limit 429 + 표준 헤더(Retry-After, X-RateLimit-*) 검증
		AtomicInteger ipHits = new AtomicInteger(0);
		when(redisRateLimiter.checkAndConsume(eq("rate-limit:auth:password-reset:ip:198.51.100.77"), anyInt(), any(Long.class)))
				.thenAnswer(inv -> {
					int hit = ipHits.incrementAndGet();
					boolean allowed = hit <= 2;
					long remaining = allowed ? (2L - hit) : 0L;
					long retryAfter = allowed ? 0L : 45L;
					return new RateLimitDecision(allowed, 2L, remaining, retryAfter);
				});

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/v1/auth/password-reset/request")
							.header("X-Forwarded-For", "198.51.100.77, 10.0.0.1")
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"email\":\"nobody@example.com\"}"))
					.andExpect(status().isOk())
					.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"));
		}

		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.header("X-Forwarded-For", "198.51.100.77, 10.0.0.1")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"nobody@example.com\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(header().string(HttpHeaders.RETRY_AFTER, "45"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT, "2"))
				.andExpect(header().string(RateLimitFilter.HEADER_RATE_LIMIT_REMAINING, "0"))
				.andExpect(jsonPath("$.code").value(RateLimitFilter.CODE_TOO_MANY_REQUESTS));
	}

	@Test
	@DisplayName("QA-E2E-3: F5 처방전 OCR 초안(MIME 3종·10MB 초과/빈파일 400·기존 약물 DUR DANGER 충돌·외부 502·RBAC)")
	void qaPrescriptionOcrDraftMimeLimitDurDangerExternalFailureAndRbac() throws Exception {
		DrugCache activeDrug = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("201900999")
				.itemName("기존복용약물정")
				.entpName("테스트제약")
				.etcOtcName("전문의약품")
				.mainIngredient("테스트성분A")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now())
				.build());

		DrugCache tylenolCache = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람(아세트아미노펜)")
				.entpName("한국존슨앤드존슨판매(유)")
				.etcOtcName("일반의약품")
				.mainIngredient("아세트아미노펜")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now())
				.build());

		DrugDurCache tylenolDur = drugDurCacheRepository.save(DrugDurCache.builder()
				.itemSeq("202106092")
				.contraindicatedItems(List.of(new DurContraindicatedTarget(
						"201900999",
						"기존복용약물정",
						"INGR-999",
						"테스트성분A",
						"병용 시 간독성 위험 증가",
						null
				)))
				.lastSyncedAt(OffsetDateTime.now())
				.build());

		medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.drugCache(activeDrug)
				.displayName("기존복용약물정")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build());

		DrugSearchItemResponse searchItem = DrugSearchItemResponse.from(tylenolCache);
		when(drugService.searchDrugs(eq("타이레놀정"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(searchItem), 0, 1, 1, 1, false));
		when(drugService.getOrSyncLightweightDrugsByItemSeqs(any()))
				.thenReturn(Map.of("202106092", tylenolCache));
		when(drugService.findDurCacheMapByItemSeqs(any()))
				.thenReturn(Map.of("202106092", tylenolDur));

		// 1. PNG / WEBP / 파라미터 포함 JPEG 업로드 + CAREGIVER_EDITOR 권한자 -> 200 OK & 기존 약물과 DUR DANGER 충돌 감지
		MockMultipartFile validPng = new MockMultipartFile("file", "rx.png", "image/png", new byte[]{10, 20, 30});
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(validPng)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.provider").value("MOCK"))
				.andExpect(jsonPath("$.data.items[0].matchedDrug.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.durCheck.hasDangerWarning").value(true))
				.andExpect(jsonPath("$.data.durCheck.conflicts[0].type").value("CONCOMITANT_CONTRAINDICATION"));

		MockMultipartFile validWebp = new MockMultipartFile("file", "rx.webp", "image/webp", new byte[]{1, 2, 3});
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(validWebp)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.provider").value("MOCK"));

		MockMultipartFile jpegWithParam = new MockMultipartFile(
				"file", "rx.jpg", "image/jpeg; charset=utf-8", new byte[]{4, 5, 6});
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(jpegWithParam)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());

		// 2. 빈 파일(0 byte), 비허용 MIME(application/pdf), 10MB 초과 파일 -> 400 OCR_INVALID_IMAGE
		MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(emptyFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.OCR_INVALID_IMAGE.getCode()));

		MockMultipartFile pdfFile = new MockMultipartFile("file", "rx.pdf", "application/pdf", new byte[]{1, 2, 3});
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(pdfFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.OCR_INVALID_IMAGE.getCode()));

		byte[] oversized = new byte[10 * 1024 * 1024 + 1];
		MockMultipartFile oversizedFile = new MockMultipartFile("file", "big.jpg", "image/jpeg", oversized);
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(oversizedFile)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.OCR_INVALID_IMAGE.getCode()));

		// 3. RBAC 차단: VIEWER / PENDING 공유자 / 제3자 -> 403 PROFILE_ACCESS_DENIED
		for (String deniedToken : List.of(viewerToken, pendingToken, strangerToken)) {
			mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
							.file(validPng)
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + deniedToken))
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));
		}

		// 4. 외부 Vision OCR API 장애 -> 502 OCR_EXTERNAL_API_ERROR
		doAnswer(inv -> {
			throw new BusinessException(ErrorCode.OCR_EXTERNAL_API_ERROR);
		}).when(prescriptionOcrClient).extract(any(byte[].class), anyString(), any());

		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(validPng)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value(ErrorCode.OCR_EXTERNAL_API_ERROR.getCode()));
	}
}
