package com.yakieum.domain.phase14;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.client.MfdsPillIdentificationClient;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.domain.drug.repository.PillIdentificationBatchRepository;
import com.yakieum.domain.drug.repository.PillIdentificationItemRepository;
import com.yakieum.domain.drug.service.PillIdentificationSyncService;
import com.yakieum.domain.drug.service.PillIdentificationSyncService.SyncResult;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RedisRateLimiter;
import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import com.yakieum.global.security.TokenRevocationService;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * TASK-P14-QA-01 독립 QA 통합 E2E 검증 테스트.
 *
 * <p>Phase 14 식약처 낱알식별(Service03) 로컬 카탈로그 DB 기반 4종 외형 조건 조합·colorClass2 매칭·
 * LIKE 특수문자 이스케이프·Redis 캐시 Hit/빈 카탈로그 미저장 폴백·병렬 동기화 부분 실패 내성 및
 * 멱등 Upsert·외부 장애 502·입력 경계 400을 교차 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"mfds.pill-identification.enabled=true",
		"mfds.pill-identification.sync-enabled=false",
		"mfds.pill-identification.sync-on-startup=false",
		"mfds.pill-identification.sync-page-size=2"
})
class Phase14QaEndToEndVerificationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PillIdentificationItemRepository itemRepository;

	@Autowired
	private PillIdentificationBatchRepository batchRepository;

	@Autowired
	private PillIdentificationSyncService syncService;

	@MockitoSpyBean
	private MfdsPillIdentificationClient mfdsPillIdentificationClient;

	@MockitoBean
	private TokenRevocationService tokenRevocationService;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private RedisRateLimiter redisRateLimiter;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	private final Map<String, String> inMemoryRedis = new ConcurrentHashMap<>();
	private String accessToken;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		inMemoryRedis.clear();
		reset(mfdsPillIdentificationClient);
		itemRepository.deleteAll();
		userRepository.deleteAll();

		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
		lenient().when(valueOps.get(anyString())).thenAnswer(inv -> inMemoryRedis.get((String) inv.getArgument(0)));
		lenient().doAnswer(inv -> {
			inMemoryRedis.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOps).set(anyString(), anyString(), any(Duration.class));
		lenient().when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);

		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(Long.class), any(Long.class)))
				.thenReturn(false);
		lenient().when(redisRateLimiter.checkAndConsume(anyString(), anyInt(), any(Long.class)))
				.thenAnswer(inv -> new RateLimitDecision(true, ((Number) inv.getArgument(1)).longValue(), 10L, 0L));

		User user = userRepository.save(User.builder()
				.email("p14-qa-user@example.com")
				.passwordHash(passwordEncoder.encode("QaPass!1234"))
				.name("Phase14QA")
				.authProvider(AuthProvider.LOCAL)
				.build());
		accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
	}

	@Test
	@DisplayName("QA-E2E-1: 4종 조건 조합, colorClass2 매칭, LIKE 특수문자(%/_) 이스케이프 및 Redis 6시간 캐시 Hit 검증")
	void qaFourConditionColor2WildcardEscapeAndRedisCacheHit() throws Exception {
		batchRepository.upsertBatch(List.of(
				new PillIdentifyItemResponse(
						"202106092", "타이레놀정500밀리그람", "한국존슨앤드존슨판매(유)",
						"장방형", "하양", null, "TYLENOL", "500",
						"흰색 장방형 정제", "해열.진통.소염제", "https://nedrug.mfds.go.kr/img/1"
				),
				new PillIdentifyItemResponse(
						"202009991", "투톤캡슐", "테스트제약",
						"장방형", "하양", "연두", "MIX_50%", "B-2",
						"하양/연두 캡슐", "순환계용약", "https://nedrug.mfds.go.kr/img/2"
				),
				new PillIdentifyItemResponse(
						"202009992", "투톤캡슐", "테스트제약",
						"원형", "빨강", "노랑", "RED100", "R-1",
						"빨강/노랑 원형", "소화기계용약", null
				)
		), OffsetDateTime.now());

		// 1. 4종 조건 대소문자 무관 조합 검색
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "장방형")
						.param("color", "하양")
						.param("printFront", "tylenol")
						.param("printBack", "500"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"));

		// 2. colorClass2 매칭 ("노랑")
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("color", "노랑"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202009992"));

		// 3. LIKE 와일드카드 문자(% / _) 이스케이프: "%" 검색 시 실제 "%"가 포함된 MIX_50% 1건만 매칭
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("printFront", "%"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202009991"));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("printFront", "_50"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202009991"));

		// 4. Redis 캐시 Hit 검증: DB를 비워도 정규화 동일 키(" 장방형 ", " 하양 ", "TYLENOL", "500")는 캐시에서 반환
		assertThat(inMemoryRedis).containsKey("drug:identify:장방형:하양:tylenol:500:0:20");
		itemRepository.deleteAll();
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", " 장방형 ")
						.param("color", " 하양 ")
						.param("printFront", "TYLENOL")
						.param("printBack", "500"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"));
	}

	@Test
	@DisplayName("QA-E2E-2: 병렬 동기화 부분 페이지 실패 내성 및 재동기화 멱등 Upsert 갱신 검증")
	void qaParallelSyncPartialFailureToleranceAndIdempotentResync() throws Exception {
		doReturn(new MfdsPageResult<>(5, List.of(
				new PillIdentifyItemResponse("40001", "동기화약1", "제약1", "원형", "하양", null, "P1", null, null, null, null),
				new PillIdentifyItemResponse("40002", "동기화약2", "제약2", "원형", "노랑", null, "P2", null, null, null, null)
		))).when(mfdsPillIdentificationClient).fetchPage(1, 2);

		// 2페이지는 일시 외부 장애 발생
		doThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR))
				.when(mfdsPillIdentificationClient).fetchPage(2, 2);

		doReturn(new MfdsPageResult<>(5, List.of(
				new PillIdentifyItemResponse("40005", "동기화약5", "제약5", "타원형", "파랑", null, "P5", null, null, null, null)
		))).when(mfdsPillIdentificationClient).fetchPage(3, 2);

		SyncResult partialResult = syncService.syncFullCatalog();
		assertThat(partialResult.succeededPages()).isEqualTo(2);
		assertThat(partialResult.failedPages()).isEqualTo(1);
		assertThat(itemRepository.count()).isEqualTo(3);

		// 2페이지 복구 및 1페이지 품목명 갱신 후 재동기화 -> 전체 5건 멱등 완성
		doReturn(new MfdsPageResult<>(5, List.of(
				new PillIdentifyItemResponse("40001", "동기화약1(최신)", "제약1", "원형", "하양", null, "P1", null, null, null, null),
				new PillIdentifyItemResponse("40002", "동기화약2", "제약2", "원형", "노랑", null, "P2", null, null, null, null)
		))).when(mfdsPillIdentificationClient).fetchPage(1, 2);
		doReturn(new MfdsPageResult<>(5, List.of(
				new PillIdentifyItemResponse("40003", "동기화약3", "제약3", "타원형", "하양", "파랑", "P3", null, null, null, null),
				new PillIdentifyItemResponse("40004", "동기화약4", "제약4", "장방형", "초록", null, "P4", null, null, null, null)
		))).when(mfdsPillIdentificationClient).fetchPage(2, 2);

		SyncResult fullResult = syncService.syncFullCatalog();
		assertThat(fullResult.succeededPages()).isEqualTo(3);
		assertThat(fullResult.failedPages()).isEqualTo(0);
		assertThat(itemRepository.count()).isEqualTo(5);

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("printFront", "p1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemName").value("동기화약1(최신)"));
	}

	@Test
	@DisplayName("QA-E2E-3: 빈 카탈로그 폴백 시 Redis 캐시 미저장, 외부 장애 502 및 입력 경계 400 검증")
	void qaEmptyCatalogFallbackDoesNotPolluteCacheAndBoundaryChecks() throws Exception {
		// 1. 입력 경계 400
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "원형")
						.param("size", "51"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 2. 빈 카탈로그 폴백 응답 -> Redis 캐시에 저장하지 않음
		PageResponse<PillIdentifyItemResponse> fallbackPage = new PageResponse<>(
				List.of(new PillIdentifyItemResponse(
						"88888", "임시폴백약", "임시제약", "원형", "하양", null, "TMP", null, null, null, null
				)),
				0, 20, 1, 1, false
		);
		doReturn(fallbackPage).when(mfdsPillIdentificationClient).identify("원형", "하양", null, null, 0, 20);

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "원형")
						.param("color", "하양"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("88888"));

		verify(mfdsPillIdentificationClient).identify("원형", "하양", null, null, 0, 20);
		assertThat(inMemoryRedis).doesNotContainKey("drug:identify:원형:하양:_:_:0:20");

		// 3. 빈 카탈로그 상태에서 외부 API 장애 시 502 DRUG_EXTERNAL_API_ERROR
		doThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR))
				.when(mfdsPillIdentificationClient).identify("삼각형", null, null, null, 0, 20);

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "삼각형"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value(ErrorCode.DRUG_EXTERNAL_API_ERROR.getCode()));
	}
}
