package com.yakieum.domain.phase14;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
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
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.RedisRateLimiter;
import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import com.yakieum.global.security.TokenRevocationService;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 14 식약처 낱알식별 로컬 카탈로그 동기화·배치 Upsert·SQL 검색 통합 테스트이다.
 *
 * <p>JDBC 배치 Upsert의 멱등 갱신, 로컬 DB SQL 기반 4종 식별 조건 검색·정렬·페이징,
 * Virtual Threads 기반 다중 페이지 병렬 동기화({@link PillIdentificationSyncService#syncFullCatalog()}) 및
 * 로컬 카탈로그가 비어 있을 때의 식약처 실연동 클라이언트 폴백 동작을 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
// 낱알식별 실연동 및 로컬 카탈로그 경로는 활성화하되 테스트 기동 시 백그라운드 자동 동기화가 개입하지 않도록 차단한다.
// sync-page-size=2로 축소해 소량 데이터(3건)만으로도 2페이지 병렬 수집·적재 경로를 결정론적으로 재현한다.
@TestPropertySource(properties = {
		"mfds.pill-identification.enabled=true",
		"mfds.pill-identification.sync-enabled=false",
		"mfds.pill-identification.sync-on-startup=false",
		"mfds.pill-identification.sync-page-size=2"
})
class Phase14PillCatalogIntegrationTest {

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

	private String accessToken;

	@BeforeEach
	void setUp() {
		reset(mfdsPillIdentificationClient);
		itemRepository.deleteAll();
		userRepository.deleteAll();

		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(Long.class), any(Long.class)))
				.thenReturn(false);
		lenient().when(redisRateLimiter.checkAndConsume(anyString(), anyInt(), any(Long.class)))
				.thenAnswer(inv -> new RateLimitDecision(true, ((Number) inv.getArgument(1)).longValue(), 10L, 0L));

		User user = userRepository.save(User.builder()
				.email("p14-user@example.com")
				.passwordHash(passwordEncoder.encode("Pass!1234"))
				.name("Phase14테스터")
				.authProvider(AuthProvider.LOCAL)
				.build());
		accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
	}

	/**
	 * JDBC 배치 Upsert의 동일 itemSeq 재적재 멱등 갱신과 로컬 DB SQL 기반 4종 조건
	 * (shape/colorClass1·2/printFront/printBack) 대소문자 무관 부분 일치 검색 및 페이징을 검증한다.
	 */
	@Test
	@DisplayName("배치 Upsert 멱등성 및 로컬 DB SQL 기반 4종 조건(shape/colorClass1-2/printFront/printBack) 대소문자 무관 검색·페이징을 검증한다")
	void localCatalogBatchUpsertAndSqlSearch() throws Exception {
		List<PillIdentifyItemResponse> initialBatch = List.of(
				new PillIdentifyItemResponse(
						"202106092",
						"타이레놀정500밀리그람",
						"한국존슨앤드존슨판매(유)",
						"장방형",
						"하양",
						null,
						"TYLENOL",
						"500",
						"흰색 장방형 정제",
						"해열.진통.소염제",
						"https://nedrug.mfds.go.kr/img/tylenol"
				),
				new PillIdentifyItemResponse(
						"202001001",
						"투톤캡슐100mg",
						"테스트제약",
						"장방형",
						"하양",
						"파랑",
						"TT-100",
						"BACK-A",
						"상부 파랑 하부 하양 캡슐",
						"기타의 순환계용약",
						"https://nedrug.mfds.go.kr/img/twotone"
				),
				new PillIdentifyItemResponse(
						"202001002",
						"가나다원형정",
						"테스트제약",
						"원형",
						"노랑",
						null,
						"GND",
						"10",
						"노란색 원형 정제",
						"소화성궤양용제",
						null
				)
		);
		int inserted = batchRepository.upsertBatch(initialBatch, OffsetDateTime.now());
		assertThat(inserted).isEqualTo(3);

		// 동일 itemSeq로 재적재할 때 행이 중복 생성되지 않고 기존 품목명·성상·이미지 등 속성만 멱등 갱신된다.
		int updated = batchRepository.upsertBatch(
				List.of(new PillIdentifyItemResponse(
						"202106092",
						"타이레놀정500밀리그람(갱신)",
						"한국존슨앤드존슨판매(유)",
						"장방형",
						"하양",
						null,
						"TYLENOL",
						"500",
						"흰색 장방형 필름코팅정제",
						"해열.진통.소염제",
						"https://nedrug.mfds.go.kr/img/tylenol-v2"
				)),
				OffsetDateTime.now()
		);
		assertThat(updated).isEqualTo(1);
		assertThat(itemRepository.count()).isEqualTo(3);

		// 1. 모양·색상·앞면 각인(소문자 입력)·뒷면 각인 4종 조건의 대소문자 무관 부분 일치 검색을 검증한다.
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "장방")
						.param("color", "하양")
						.param("printFront", "tylen")
						.param("printBack", "500"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.content[0].itemName").value("타이레놀정500밀리그람(갱신)"));

		// 2. color 조건이 colorClass1뿐 아니라 투톤 제형의 colorClass2에도 매칭되는지 확인한다.
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("color", "파랑"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202001001"));

		// 3. 동일 모양 2건에 대해 size=1 페이징과 품목명 오름차순 정렬 및 hasNext 전환을 검증한다.
		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "장방형")
						.param("page", "0")
						.param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.totalPages").value(2))
				.andExpect(jsonPath("$.data.hasNext").value(true))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"));

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "장방형")
						.param("page", "1")
						.param("size", "1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.hasNext").value(false))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202001001"));
	}

	/**
	 * syncFullCatalog()가 sync-page-size=2 설정으로 1~2페이지를 수집해 로컬 DB에 배치 Upsert한 뒤,
	 * 별도 재기동 없이 /api/v1/drugs/identify 로컬 SQL 검색에 즉시 반영되는지 검증한다.
	 */
	@Test
	@DisplayName("병렬 동기화 실행 후 로컬 DB에 적재된 데이터로 즉시 검색할 수 있다")
	void syncFullCatalogPopulatesDatabaseForIdentifySearch() throws Exception {
		doReturn(new MfdsPageResult<>(3, List.of(
				new PillIdentifyItemResponse("30001", "동기화약A", "제약A", "타원형", "초록", null, "SYNC-A", null, null, null, null),
				new PillIdentifyItemResponse("30002", "동기화약B", "제약B", "원형", "분홍", null, "SYNC-B", null, null, null, null)
		))).when(mfdsPillIdentificationClient).fetchPage(1, 2);

		doReturn(new MfdsPageResult<>(3, List.of(
				new PillIdentifyItemResponse("30003", "동기화약C", "제약C", "타원형", "하양", "초록", "SYNC-C", "99", null, null, null)
		))).when(mfdsPillIdentificationClient).fetchPage(2, 2);

		SyncResult result = syncService.syncFullCatalog();
		assertThat(result.succeededPages()).isEqualTo(2);
		assertThat(result.upsertedCount()).isEqualTo(3);
		assertThat(itemRepository.count()).isEqualTo(3);

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "타원형")
						.param("color", "초록"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2));
	}

	/**
	 * 초기 기동이나 동기화 이전처럼 로컬 카탈로그 테이블이 비어 있는 경우
	 * 낱알식별 API가 식약처 실연동 클라이언트(MfdsPillIdentificationClient.identify)로 안전하게 폴백 응답하는지 검증한다.
	 */
	@Test
	@DisplayName("로컬 카탈로그가 비어 있으면 실연동 클라이언트로 폴백 응답한다")
	void emptyCatalogFallsBackToClient() throws Exception {
		PageResponse<PillIdentifyItemResponse> fallbackPage = new PageResponse<>(
				List.of(new PillIdentifyItemResponse(
						"99999",
						"폴백의약품",
						"폴백제약",
						"원형",
						"하양",
						null,
						"FB",
						null,
						null,
						null,
						null
				)),
				0,
				20,
				1,
				1,
				false
		);
		doReturn(fallbackPage).when(mfdsPillIdentificationClient)
				.identify("원형", "하양", null, null, 0, 20);

		mockMvc.perform(get("/api/v1/drugs/identify")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("shape", "원형")
						.param("color", "하양"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("99999"));

		verify(mfdsPillIdentificationClient).identify("원형", "하양", null, null, 0, 20);
	}
}
