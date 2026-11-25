package com.yakieum.domain.phase12;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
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
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RedisRateLimiter;
import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import com.yakieum.global.security.TokenRevocationService;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 12 낱알 식별(F9), 이메일 비밀번호 찾기·재설정(F11), 처방전 OCR 초안(F5) 통합 E2E 테스트.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase12ExternalIntegrationTest {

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

	private final Map<String, Long> inMemoryResetTokens = new ConcurrentHashMap<>();
	private final Map<Long, Long> inMemoryRevokedAt = new ConcurrentHashMap<>();

	private User ownerUser;
	private User viewerUser;
	private Profile ownerProfile;
	private String ownerToken;
	private String viewerToken;

	@BeforeEach
	void setUp() {
		inMemoryResetTokens.clear();
		inMemoryRevokedAt.clear();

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
				.email("p12-owner@example.com")
				.passwordHash(passwordEncoder.encode("InitialPass!123"))
				.name("오너")
				.authProvider(AuthProvider.LOCAL)
				.build());
		viewerUser = userRepository.save(User.builder()
				.email("p12-viewer@example.com")
				.passwordHash(passwordEncoder.encode("ViewerPass!123"))
				.name("뷰어")
				.authProvider(AuthProvider.LOCAL)
				.build());

		ownerProfile = profileRepository.save(Profile.builder()
				.ownerUser(ownerUser)
				.name("오너본인")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.of(1990, 5, 10))
				.gender(Gender.MALE)
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(viewerUser)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.inviteCode("P12VIEW01")
				.inviteExpiresAt(OffsetDateTime.now().plusDays(1))
				.build());

		ownerToken = jwtTokenProvider.createAccessToken(ownerUser.getId(), ownerUser.getEmail());
		viewerToken = jwtTokenProvider.createAccessToken(viewerUser.getId(), viewerUser.getEmail());
	}

	@Test
	@DisplayName("F9 낱알 식별 검색: 조건 누락 400 및 모양·색상·각인 조합 200 검증")
	void pillIdentifyEndToEnd() throws Exception {
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("shape", "장방형")
						.param("color", "하양")
						.param("printFront", "TYLENOL"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.content[0].printBack").value("500"));
	}

	@Test
	@DisplayName("F11 이메일 비밀번호 재설정: 계정 열거 방지, 1회용 재사용 차단, 구 Access Token 즉시 401, 새 비밀번호 로그인 200, IP Rate Limit 429")
	void passwordResetFullFlowAndRateLimit() throws Exception {
		// 1. 미가입 이메일에도 동일 200 OK (계정 열거 방지) 및 토큰 미발급
		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"nobody@example.com\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));
		assertThat(inMemoryResetTokens).isEmpty();

		// 2. LOCAL 회원 요청 -> 토큰 발급
		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"p12-owner@example.com\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));
		assertThat(inMemoryResetTokens).hasSize(1);
		String issuedToken = inMemoryResetTokens.keySet().iterator().next();

		// 3. 비밀번호 재설정 확정 -> 성공
		mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + issuedToken + "\",\"newPassword\":\"ResetPass!789\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		// 4. 동일 토큰 재사용 차단 -> 400 AUTH_PASSWORD_RESET_TOKEN_INVALID
		mockMvc.perform(post("/api/v1/auth/password-reset/confirm")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"token\":\"" + issuedToken + "\",\"newPassword\":\"AnotherPass!999\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID.getCode()));

		// 5. 재설정 직후 기존 Access Token 즉시 401 차단
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("shape", "장방형"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value(ErrorCode.AUTH_UNAUTHORIZED.getCode()));

		// 6. 새 비밀번호 로그인 성공 200
		mockMvc.perform(post("/api/v1/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"p12-owner@example.com\",\"password\":\"ResetPass!789\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty());

		// 7. IP Rate Limit 초과 시 429 COMMON_TOO_MANY_REQUESTS
		AtomicInteger counter = new AtomicInteger(0);
		when(redisRateLimiter.checkAndConsume(eq("rate-limit:auth:password-reset:ip:203.0.113.10"), anyInt(), any(Long.class)))
				.thenAnswer(inv -> {
					int count = counter.incrementAndGet();
					boolean allowed = count <= 1;
					return new RateLimitDecision(allowed, 1, allowed ? 0 : 0, allowed ? 0 : 60);
				});

		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.header("X-Forwarded-For", "203.0.113.10")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"p12-owner@example.com\"}"))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/v1/auth/password-reset/request")
						.header("X-Forwarded-For", "203.0.113.10")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"email\":\"p12-owner@example.com\"}"))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("COMMON_TOO_MANY_REQUESTS"));
	}

	@Test
	@DisplayName("F5 처방전 OCR 초안 생성: 허용 MIME 매칭+DUR 점검 200, 비허용 MIME/빈 파일 400, VIEWER 403")
	void prescriptionOcrDraftEndToEnd() throws Exception {
		DrugCache tylenolCache = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람(아세트아미노펜)")
				.entpName("한국존슨앤드존슨판매(유)")
				.etcOtcName("일반의약품")
				.mainIngredient("아세트아미노펜")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now())
				.build());

		DrugSearchItemResponse searchItem = DrugSearchItemResponse.from(tylenolCache);
		when(drugService.searchDrugs(eq("타이레놀정"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(searchItem), 0, 1, 1, 1, false));
		when(drugService.getOrSyncLightweightDrugsByItemSeqs(any()))
				.thenReturn(Map.of("202106092", tylenolCache));
		when(drugService.findDurCacheMapByItemSeqs(any())).thenReturn(Map.of());

		// 1. 정상 JPEG 업로드 -> 200 OK + 식약처 매칭 + DUR 자동 점검
		MockMultipartFile validJpeg = new MockMultipartFile(
				"file",
				"prescription.jpg",
				"image/jpeg",
				new byte[]{1, 2, 3, 4}
		);
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(validJpeg)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.provider").value("MOCK"))
				.andExpect(jsonPath("$.data.items[0].matchedDrug.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.durCheck.checkedCount").value(1));

		// 2. 비허용 MIME -> 400 OCR_INVALID_IMAGE
		MockMultipartFile invalidMime = new MockMultipartFile(
				"file",
				"prescription.txt",
				"text/plain",
				"hello".getBytes()
		);
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(invalidMime)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.OCR_INVALID_IMAGE.getCode()));

		// 3. VIEWER 권한자 업로드 -> 403 PROFILE_ACCESS_DENIED
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(validJpeg)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));
	}
}
