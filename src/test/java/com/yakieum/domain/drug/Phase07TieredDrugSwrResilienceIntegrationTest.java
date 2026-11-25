package com.yakieum.domain.drug;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yakieum.domain.drug.client.MfdsDurClient;
import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsDurModels.MfdsDurItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient;
import com.yakieum.domain.drug.client.MfdsPermitClient;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.yakieum.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P07-QA-01: Phase 07 의약품 3단계 선택적 조회(Tier 1 검색 선캐싱 -> Tier 2 경량 병렬 dur-check·약물 등록 -> Tier 3 상세 지연 로드),
 * 만료 캐시 Stale-While-Revalidate(SWR) 비동기 갱신·중복 방지·외부 장애 폴백 및 오프라인 복약 체크 큐(Option 2-B) 재전송 E2E 통합 QA 검증 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase07TieredDrugSwrResilienceIntegrationTest {

	private static final ZoneId SEOUL_ZONE = ZoneId.of("Asia/Seoul");

	@Autowired
	private WebApplicationContext webApplicationContext;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private ProfileShareRepository profileShareRepository;

	@Autowired
	private ProfileRepository profileRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private DrugDurCacheRepository drugDurCacheRepository;

	@Autowired
	private DrugCacheRepository drugCacheRepository;

	@Autowired
	private DrugService drugService;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@MockitoBean
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	@MockitoBean
	private MfdsPermitClient mfdsPermitClient;

	@MockitoBean
	private MfdsDurClient mfdsDurClient;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	private final Map<Long, String> inMemoryRefreshTokens = new ConcurrentHashMap<>();
	private final Map<String, String> inMemoryRedisCache = new ConcurrentHashMap<>();

	private MockMvc mockMvc;
	private ValueOperations<String, String> valueOperations;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
				.apply(springSecurity())
				.defaultResponseCharacterEncoding(StandardCharsets.UTF_8)
				.build();

		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
		drugDurCacheRepository.deleteAllInBatch();
		drugCacheRepository.deleteAllInBatch();

		inMemoryRefreshTokens.clear();
		inMemoryRedisCache.clear();
		reset(mfdsEasyDrugClient, mfdsPermitClient, mfdsDurClient, refreshTokenRepository, stringRedisTemplate);

		doAnswer(inv -> {
			inMemoryRefreshTokens.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());
		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(inv -> Optional.ofNullable(inMemoryRefreshTokens.get(inv.getArgument(0))));
		doAnswer(inv -> {
			inMemoryRefreshTokens.remove(inv.getArgument(0));
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		valueOperations = mock(ValueOperations.class);
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
		when(valueOperations.get(anyString()))
				.thenAnswer(inv -> inMemoryRedisCache.get(inv.getArgument(0)));
		doAnswer(inv -> {
			inMemoryRedisCache.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOperations).set(anyString(), anyString(), any(Duration.class));
	}

	@Test
	@DisplayName("시나리오 1: Tier 1 검색 요약 선캐싱 -> Tier 2 다건 dur-check·약물 등록 경량 병렬 동기화 -> Tier 3 상세 지연 로드(중복 이미지/DUR 호출 생략) E2E 검증")
	void tier1ToTier2ToTier3SelectiveFetchPipelineAndLightweightMedicationCreate() throws Exception {
		String accessToken = signupAndGetAccessToken("p07_tier_qa@yakieum.com", "티어검증자");
		Long seniorProfileId = createProfile(
				accessToken,
				"할아버지",
				"PARENT",
				LocalDate.now(SEOUL_ZONE).minusYears(74).toString(),
				"MALE",
				"페니실린",
				false
		);

		// 1. Tier 1: GET /api/v1/drugs/search?keyword=리피토
		// -> searchPermitList 1회만 호출되고, 허가상세 XML / e약은요 / DUR 8종은 호출되지 않으며,
		//    drug_caches 테이블에 경량 요약(isLightweightSummary=true, permitSyncedAt=null, 이미지/주성분 포함)이 선캐싱됨을 검증한다.
		MfdsPermitListItem lipitorListItem = new MfdsPermitListItem(
				"200410090",
				"리피토정10밀리그램(아토르바스타틴칼슘삼수화물)",
				"비아트리스코리아(주)",
				"전문의약품",
				"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/200410090",
				"정상",
				"Atorvastatin Calcium Trihydrate",
				null,
				null
		);
		when(mfdsPermitClient.searchPermitList("리피토", null, 1, 10))
				.thenReturn(new MfdsPageResult<>(1, List.of(lipitorListItem)));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "리피토")
						.param("page", "0")
						.param("size", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.content[0].itemImageUrl").value("https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/200410090"))
				.andExpect(jsonPath("$.data.content[0].etcOtcName").value("전문의약품"));

		DrugCache tier1CachedLipitor = drugCacheRepository.findByItemSeq("200410090").orElseThrow();
		assertThat(tier1CachedLipitor.isLightweightSummary()).isTrue();
		assertThat(tier1CachedLipitor.getPermitSyncedAt()).isNull();
		assertThat(tier1CachedLipitor.getEfcyQesitm()).isNull();
		assertThat(tier1CachedLipitor.getUseMethodQesitm()).isNull();
		assertThat(tier1CachedLipitor.getItemImageUrl())
				.isEqualTo("https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/200410090");
		assertThat(tier1CachedLipitor.getMainIngredient()).isEqualTo("Atorvastatin Calcium Trihydrate");
		assertThat(drugDurCacheRepository.findByItemSeq("200410090")).isEmpty();

		verify(mfdsPermitClient, never()).findPermitDetailByItemSeq(anyString());
		verify(mfdsEasyDrugClient, never()).findByItemSeq(anyString());
		verify(mfdsDurClient, never()).fetchSafetyBundleByItemSeq(anyString());

		// 2. Tier 2: POST /api/v1/profiles/{profileId}/medications/dur-check
		// -> Tier 1에서 선캐싱된 "200410090"과 미캐시 품목 2건("200808876", "202106092")을 일괄 점검한다.
		// -> "200410090"은 품목 API 재호출 없이 DUR만 동기화하고,
		//    미캐시 2건은 무거운 허가상세 XML·e약은요 없이 Virtual Threads로 동시 병렬 경량 동기화됨을 검증한다.
		CountDownLatch uncachedParallelLatch = new CountDownLatch(2);
		MfdsPermitListItem norvascListItem = new MfdsPermitListItem(
				"200808876",
				"노바스크정5밀리그람",
				"한국화이자제약(주)",
				"전문의약품",
				"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/200808876",
				"정상",
				"암로디핀베실산염",
				null,
				null
		);
		MfdsPermitListItem tylenolListItem = new MfdsPermitListItem(
				"202106092",
				"타이레놀정500밀리그람",
				"켄뷰코리아판매유한회사",
				"일반의약품",
				"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/202106092",
				"정상",
				"아세트아미노펜",
				null,
				null
		);

		when(mfdsPermitClient.searchPermitList(null, "200808876", 1, 1)).thenAnswer(inv -> {
			uncachedParallelLatch.countDown();
			assertThat(uncachedParallelLatch.await(1500, TimeUnit.MILLISECONDS)).isTrue();
			return new MfdsPageResult<>(1, List.of(norvascListItem));
		});
		when(mfdsPermitClient.searchPermitList(null, "202106092", 1, 1)).thenAnswer(inv -> {
			uncachedParallelLatch.countDown();
			assertThat(uncachedParallelLatch.await(1500, TimeUnit.MILLISECONDS)).isTrue();
			return new MfdsPageResult<>(1, List.of(tylenolListItem));
		});

		DurSafetyBundle lipitorDurBundle = new DurSafetyBundle(
				List.of(durConcomitant("200410090", "리피토정10밀리그램", "200808876", "노바스크정5밀리그람", "횡문근융해증 위험 병용주의")),
				List.of(),
				List.of(),
				List.of(),
				List.of(),
				List.of(durSingleRule("200410090", "노인주의", "고령자 근육병증 위험 주의", null)),
				List.of(),
				List.of()
		);
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("200410090")).thenReturn(lipitorDurBundle);
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("200808876")).thenReturn(emptyDurBundle());
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("202106092")).thenReturn(emptyDurBundle());

		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", seniorProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["200410090", "200808876", "202106092"],
								  "includeActiveMedications": true
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.checkedCount").value(3))
				.andExpect(jsonPath("$.data.hasDangerWarning").value(true))
				.andExpect(jsonPath("$.data.hasWarning").value(true))
				.andExpect(jsonPath("$.data.conflicts.length()").value(1))
				.andExpect(jsonPath("$.data.conflicts[0].type").value("CONCOMITANT_CONTRAINDICATION"))
				.andExpect(jsonPath("$.data.conflicts[0].sourceItemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.conflicts[0].targetItemSeq").value("200808876"));

		// Tier 1 선캐싱된 "200410090"은 Tier 2에서 searchPermitList(null, "200410090", 1, 1) 미호출,
		// 전체 Tier 2 과정에서 무거운 findPermitDetailByItemSeq / mfdsEasyDrugClient.findByItemSeq 호출 0회 검증
		verify(mfdsPermitClient, never()).searchPermitList(isNull(), eq("200410090"), anyInt(), anyInt());
		verify(mfdsPermitClient, times(1)).searchPermitList(null, "200808876", 1, 1);
		verify(mfdsPermitClient, times(1)).searchPermitList(null, "202106092", 1, 1);
		verify(mfdsPermitClient, never()).findPermitDetailByItemSeq(anyString());
		verify(mfdsEasyDrugClient, never()).findByItemSeq(anyString());
		verify(mfdsDurClient, times(1)).fetchSafetyBundleByItemSeq("200410090");
		verify(mfdsDurClient, times(1)).fetchSafetyBundleByItemSeq("200808876");
		verify(mfdsDurClient, times(1)).fetchSafetyBundleByItemSeq("202106092");

		// Tier 2 직후 3건 모두 drug_caches에는 경량 요약(isLightweightSummary=true) 상태로 유지되고, drug_dur_caches는 3건 모두 생성됨
		assertThat(drugCacheRepository.findByItemSeq("200410090").orElseThrow().isLightweightSummary()).isTrue();
		assertThat(drugCacheRepository.findByItemSeq("200808876").orElseThrow().isLightweightSummary()).isTrue();
		assertThat(drugCacheRepository.findByItemSeq("202106092").orElseThrow().isLightweightSummary()).isTrue();
		assertThat(drugDurCacheRepository.findByItemSeqIn(List.of("200410090", "200808876", "202106092"))).hasSize(3);

		// 3. Tier 2 약물 등록: POST /api/v1/profiles/{profileId}/medications
		// -> 이미 경량 요약 + DUR 캐시가 존재하므로 외부 API 추가 호출 0회로 즉시 약물 등록 및 노인주의 경고 반환
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", seniorProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeq": "200410090",
								  "displayName": "리피토정10밀리그램",
								  "groupName": "고지혈증약",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 30.0
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.drugInfo.itemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.drugInfo.etcOtcName").value("전문의약품"))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andExpect(jsonPath("$.data.warnings[0].target").value("SENIOR"));

		assertThat(drugCacheRepository.findByItemSeq("200410090").orElseThrow().isLightweightSummary()).isTrue();
		verify(mfdsPermitClient, never()).findPermitDetailByItemSeq(anyString());
		verify(mfdsEasyDrugClient, never()).findByItemSeq(anyString());

		// 4. Tier 3 상세 조회: GET /api/v1/drugs/200410090?profileId={seniorProfileId}
		// -> 경량 요약 상태를 감지해 허가상세 XML + e약은요 본문을 지연 로드하여 완결(isLightweightSummary=false)하되,
		//    Tier 1에서 이미 확보한 이미지 URL 덕분에 searchPermitList(null, "200410090", 1, 1)을 생략하고,
		//    Tier 2에서 이미 동기화한 DrugDurCache 덕분에 fetchSafetyBundleByItemSeq("200410090") 재호출도 생략함을 검증한다.
		MfdsPermitDetailItem lipitorPermitDetail = new MfdsPermitDetailItem(
				"200410090",
				"리피토정10밀리그램(아토르바스타틴칼슘삼수화물)",
				"비아트리스코리아(주)",
				"전문의약품",
				"흰색의 타원형 필름코팅정제",
				"아토르바스타틴칼슘삼수화물 10.85mg",
				"정상",
				"기밀용기, 실온(1~30℃) 보관",
				"<DOC><SECTION><ARTICLE><PARAGRAPH>원발성 고콜레스테롤혈증 및 복합형 이상지질혈증 치료</PARAGRAPH></ARTICLE></SECTION></DOC>",
				"<DOC><SECTION><ARTICLE><PARAGRAPH>1일 1회 10mg 복용</PARAGRAPH></ARTICLE></SECTION></DOC>",
				"<DOC><SECTION><ARTICLE title=\"1. 경고\"><PARAGRAPH>활동성 간질환 환자 투여 금기</PARAGRAPH></ARTICLE></SECTION></DOC>",
				null,
				"36개월"
		);
		when(mfdsPermitClient.findPermitDetailByItemSeq("200410090")).thenReturn(Optional.of(lipitorPermitDetail));
		when(mfdsEasyDrugClient.findByItemSeq("200410090")).thenReturn(Optional.empty());

		mockMvc.perform(get("/api/v1/drugs/200410090")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("profileId", seniorProfileId.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.dataSource").value("PERMIT_INFO"))
				.andExpect(jsonPath("$.data.efcyQesitm").value("원발성 고콜레스테롤혈증 및 복합형 이상지질혈증 치료"))
				.andExpect(jsonPath("$.data.useMethodQesitm").value("1일 1회 10mg 복용"))
				.andExpect(jsonPath("$.data.atpnWarnQesitm").value(org.hamcrest.Matchers.containsString("활동성 간질환 환자 투여 금기")))
				.andExpect(jsonPath("$.data.itemImageUrl").value("https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/200410090"))
				.andExpect(jsonPath("$.data.durSummary.hasElderlyCaution").value(true));

		DrugCache tier3CompletedLipitor = drugCacheRepository.findByItemSeq("200410090").orElseThrow();
		assertThat(tier3CompletedLipitor.isLightweightSummary()).isFalse();
		assertThat(tier3CompletedLipitor.getPermitSyncedAt()).isNotNull();
		assertThat(tier3CompletedLipitor.getEfcyQesitm()).isEqualTo("원발성 고콜레스테롤혈증 및 복합형 이상지질혈증 치료");

		verify(mfdsPermitClient, times(1)).findPermitDetailByItemSeq("200410090");
		verify(mfdsEasyDrugClient, times(1)).findByItemSeq("200410090");
		verify(mfdsPermitClient, never()).searchPermitList(isNull(), eq("200410090"), anyInt(), anyInt());
		verify(mfdsDurClient, times(1)).fetchSafetyBundleByItemSeq("200410090");
	}

	@Test
	@DisplayName("시나리오 2: 만료된 상세 완결 캐시의 SWR(즉시 반환 + 백그라운드 Virtual Thread 비동기 갱신·중복 방지) 및 외부 API 장애 시 기존 캐시 폴백 E2E 검증")
	void tier3ExpiredCacheSwrAsyncRefreshInFlightDeduplicationAndStaleFallback() throws Exception {
		String accessToken = signupAndGetAccessToken("p07_swr_qa@yakieum.com", "SWR검증자");

		// 1. TTL(168시간)이 만료된(200시간 전 동기화) 상세 완결 DrugCache + DrugDurCache 준비
		OffsetDateTime expiredTime = OffsetDateTime.now().minusHours(200);
		drugCacheRepository.saveAndFlush(DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람(만료캐시)")
				.entpName("켄뷰코리아판매유한회사")
				.etcOtcName("일반의약품")
				.dataSource(DrugDataSource.HYBRID)
				.efcyQesitm("만료 전 기존 효능 텍스트")
				.useMethodQesitm("만료 전 복용법")
				.itemImageUrl("https://nedrug.mfds.go.kr/img/202106092")
				.lastSyncedAt(expiredTime)
				.permitSyncedAt(expiredTime)
				.build());
		drugDurCacheRepository.saveAndFlush(DrugDurCache.builder()
				.itemSeq("202106092")
				.dosageCautionContent("기존 용량주의: 1일 최대 4000mg")
				.lastSyncedAt(expiredTime)
				.build());

		CountDownLatch swrStartedLatch = new CountDownLatch(1);
		CountDownLatch releaseSwrLatch = new CountDownLatch(1);

		when(mfdsPermitClient.findPermitDetailByItemSeq("202106092")).thenAnswer(inv -> {
			swrStartedLatch.countDown();
			assertThat(releaseSwrLatch.await(3, TimeUnit.SECONDS)).isTrue();
			return Optional.of(new MfdsPermitDetailItem(
					"202106092",
					"타이레놀정500밀리그람(SWR최신갱신)",
					"켄뷰코리아판매유한회사",
					"일반의약품",
					"흰색 장방형 정제",
					"아세트아미노펜 500mg",
					"정상",
					"밀폐용기, 실온보관",
					"<DOC><SECTION><ARTICLE><PARAGRAPH>허가상세 갱신 효능</PARAGRAPH></ARTICLE></SECTION></DOC>",
					"<DOC><SECTION><ARTICLE><PARAGRAPH>허가상세 갱신 용법</PARAGRAPH></ARTICLE></SECTION></DOC>",
					null,
					null,
					"36개월"
			));
		});
		when(mfdsEasyDrugClient.findByItemSeq("202106092")).thenReturn(Optional.of(new MfdsDrugItem(
				"켄뷰코리아판매유한회사",
				"타이레놀정500밀리그람(SWR최신갱신)",
				"202106092",
				"<p>SWR 비동기 갱신된 해열 및 진통 효능</p>",
				"<p>1회 1~2정씩 1일 3~4회 복용</p>",
				null, null, null, null, null, null, null,
				"https://nedrug.mfds.go.kr/img/202106092"
		)));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("202106092")).thenReturn(new DurSafetyBundle(
				List.of(),
				List.of(),
				List.of(),
				List.of(durSingleRule("202106092", "용량주의", "SWR 갱신 용량주의: 1일 최대 4,000mg 초과 금기", null)),
				List.of(),
				List.of(durSingleRule("202106092", "노인주의", "SWR 신규 추가 노인주의", null)),
				List.of(),
				List.of()
		));

		// 2. 첫 번째 상세 조회 요청 -> 백그라운드 SWR이 블로킹된 상태에서도 사용자 HTTP 응답은 즉시 만료 캐시 본문(200 OK)을 반환해야 함
		mockMvc.perform(get("/api/v1/drugs/202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemName").value("타이레놀정500밀리그람(만료캐시)"))
				.andExpect(jsonPath("$.data.efcyQesitm").value("만료 전 기존 효능 텍스트"))
				.andExpect(jsonPath("$.data.durSummary.hasElderlyCaution").value(false));

		assertThat(swrStartedLatch.await(2, TimeUnit.SECONDS)).isTrue();

		// 3. SWR 진행 중 두 번째 동시 요청 -> In-Flight 중복 방지 가드로 추가 외부 호출 없이 즉시 기존 캐시 반환
		mockMvc.perform(get("/api/v1/drugs/202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemName").value("타이레놀정500밀리그람(만료캐시)"));

		// 4. 백그라운드 SWR 블로킹 해제 후 DB 비동기 반영 완료 대기
		releaseSwrLatch.countDown();
		verify(mfdsDurClient, timeout(2000).times(1)).fetchSafetyBundleByItemSeq("202106092");

		long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
		while (System.nanoTime() < deadlineNanos) {
			DrugCache current = drugCacheRepository.findByItemSeq("202106092").orElseThrow();
			if ("타이레놀정500밀리그람(SWR최신갱신)".equals(current.getItemName())) {
				break;
			}
			Thread.sleep(20);
		}
		assertThat(drugCacheRepository.findByItemSeq("202106092").orElseThrow().getItemName())
				.isEqualTo("타이레놀정500밀리그람(SWR최신갱신)");
		verify(mfdsPermitClient, times(1)).findPermitDetailByItemSeq("202106092");

		// 5. SWR 완료 후 세 번째 상세 조회 -> 추가 외부 API 호출 없이 최신 갱신된 DrugCache + DrugDurCache가 반환됨
		mockMvc.perform(get("/api/v1/drugs/202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemName").value("타이레놀정500밀리그람(SWR최신갱신)"))
				.andExpect(jsonPath("$.data.efcyQesitm").value("SWR 비동기 갱신된 해열 및 진통 효능"))
				.andExpect(jsonPath("$.data.durSummary.hasDosageCaution").value(true))
				.andExpect(jsonPath("$.data.durSummary.hasElderlyCaution").value(true))
				.andExpect(jsonPath("$.data.durSummary.elderlyCautionContent").value(org.hamcrest.Matchers.containsString("SWR 신규 추가 노인주의")));

		// 6. 외부 API 전면 장애 시 만료 캐시 폴백 및 통합 검색 로컬 DB 폴백 검증
		drugCacheRepository.saveAndFlush(DrugCache.builder()
				.itemSeq("199900001")
				.itemName("아스피린프로텍트정100밀리그램")
				.entpName("바이엘코리아(주)")
				.etcOtcName("전문의약품")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.efcyQesitm("혈전 생성 억제")
				.lastSyncedAt(expiredTime)
				.permitSyncedAt(expiredTime)
				.build());

		when(mfdsPermitClient.findPermitDetailByItemSeq("199900001"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsEasyDrugClient.findByItemSeq("199900001"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("199900001"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		mockMvc.perform(get("/api/v1/drugs/199900001")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemName").value("아스피린프로텍트정100밀리그램"))
				.andExpect(jsonPath("$.data.efcyQesitm").value("혈전 생성 억제"));

		// 통합 검색 시 허가목록 API와 e약은요 API가 모두 장애를 일으켜도 로컬 DB 캐시로 폴백하여 200 OK를 반환한다
		when(mfdsPermitClient.searchPermitList("타이레놀", null, 1, 10))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsEasyDrugClient.searchByItemName("타이레놀", 1, 10))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "타이레놀"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"));
	}

	@Test
	@DisplayName("시나리오 3: 백엔드 배치(processMissedIntakeLogs)로 MISSED 전환된 복약 기록에 대한 오프라인 큐(Option 2-B) 재전송·타임스탬프 보존·다중 기기 중복 충돌 방어 E2E 검증")
	void offlineIntakeCheckQueueReplayWithBatchMissedTransitionAndMultiDeviceConflictGuard() throws Exception {
		String ownerToken = signupAndGetAccessToken("p07_queue_owner@yakieum.com", "김소유");
		String caregiverToken = signupAndGetAccessToken("p07_queue_caregiver@yakieum.com", "이보호");

		Long profileId = createProfile(
				ownerToken,
				"아버지",
				"PARENT",
				"1952-09-15",
				"MALE",
				null,
				false
		);
		inviteAndAccept(ownerToken, caregiverToken, profileId, "CAREGIVER_EDITOR");

		// Tier 1 선캐싱된 약물(200410090) 준비 후 Tier 2 약물 등록 (1회 1.5정, 초기 잔여 수량 6.0정 -> 1회 복용 시 4.5정으로 lowStockWarning=true 진입)
		drugCacheRepository.saveAndFlush(DrugCache.builder()
				.itemSeq("200410090")
				.itemName("리피토정10밀리그램")
				.entpName("비아트리스코리아(주)")
				.etcOtcName("전문의약품")
				.mainIngredient("Atorvastatin Calcium Trihydrate")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now())
				.permitSyncedAt(null)
				.build());
		drugDurCacheRepository.saveAndFlush(DrugDurCache.builder()
				.itemSeq("200410090")
				.lastSyncedAt(OffsetDateTime.now())
				.build());

		MvcResult medResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeq": "200410090",
								  "displayName": "리피토정10밀리그램",
								  "groupName": "아침저녁혈관약",
								  "dosageAmount": 1.5,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 6.0
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long medicationId = readLong(medResult, "$.data.medicationId");

		LocalDate today = LocalDate.now(SEOUL_ZONE);

		// 아침(08:00), 점심(12:30) 스케줄 2건 일괄 등록 -> 당일 PENDING 로그 2건 선생성
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    {
								      "medicationId": %d,
								      "scheduleType": "TIME_SLOT",
								      "timeSlot": "MORNING",
								      "mealTiming": "AFTER_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    },
								    {
								      "medicationId": %d,
								      "scheduleType": "TIME_SLOT",
								      "timeSlot": "LUNCH",
								      "mealTiming": "AFTER_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(medicationId, today, medicationId, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.createdCount").value(2));

		MvcResult checklistResult = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs.length()").value(2))
				.andReturn();
		Long morningLogId = readLong(checklistResult, "$.data.logs[0].logId");
		Long lunchLogId = readLong(checklistResult, "$.data.logs[1].logId");

		// 1. 실제 IntakeNotificationBatchService.processMissedIntakeLogs 호출로 당일 16:00 시점 유예 시간 경과 -> 2건 모두 MISSED 자동 전환
		OffsetDateTime afterLunchThreshold = ZonedDateTime.of(today, LocalTime.of(16, 0), SEOUL_ZONE).toOffsetDateTime();
		int missedCount = intakeNotificationBatchService.processMissedIntakeLogs(afterLunchThreshold);
		assertThat(missedCount).isEqualTo(2);
		assertThat(intakeLogRepository.findById(morningLogId).orElseThrow().getStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(intakeLogRepository.findById(lunchLogId).orElseThrow().getStatus()).isEqualTo(IntakeStatus.MISSED);

		// 2. 오프라인 상태에서 아침 08:03:20에 탭했던 큐가 온라인 복구 후 재전송됨
		// -> MISSED -> TAKEN 정상 복구 전이, 클라이언트가 보낸 과거 actualTakenAt 보존, 잔여 수량 6.0 -> 4.5 차감 및 lowStockWarning=true 전환
		String offlineTappedAt = "2026-11-15T08:03:20+09:00";
		MvcResult morningReplay = mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "actualTakenAt": "%s",
								  "note": "오프라인 아침 식후 복용 큐 재전송"
								}
								""".formatted(offlineTappedAt)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("MISSED"))
				.andExpect(jsonPath("$.data.currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(4.5))
				.andExpect(jsonPath("$.data.lowStockWarning").value(true))
				.andReturn();
		assertThat(OffsetDateTime.parse(readString(morningReplay, "$.data.actualTakenAt")).toInstant())
				.isEqualTo(OffsetDateTime.parse(offlineTappedAt).toInstant());

		// 3. 네트워크 타임아웃 재시도 또는 공동 보호자 기기에서 동일 TAKEN 중복 재전송 시
		// -> 400 INTAKE_INVALID_STATUS_TRANSITION 반환 및 잔여 수량 4.5 불변 보장
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "actualTakenAt": "2026-11-15T08:10:00+09:00"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION.getCode()));

		assertThat(medicationRepository.findById(medicationId).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("4.50");

		// 4. 점심 MISSED 로그에 대해 보호자가 오프라인 SKIPPED 큐 재전송 -> MISSED -> SKIPPED 복구 전이 및 수량 4.5 유지
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, lunchLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "SKIPPED",
								  "note": "점심 외출로 건너뜀 큐 동기화"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("MISSED"))
				.andExpect(jsonPath("$.data.currentStatus").value("SKIPPED"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(4.5));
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

	private Long createProfile(
			String accessToken,
			String name,
			String relationship,
			String birthDate,
			String gender,
			String allergyMemo,
			boolean pregnantOrNursing
	) throws Exception {
		String allergyField = allergyMemo != null ? "\"%s\"".formatted(allergyMemo) : "null";
		MvcResult result = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "%s",
								  "relationship": "%s",
								  "birthDate": "%s",
								  "gender": "%s",
								  "allergyMemo": %s,
								  "pregnantOrNursing": %s
								}
								""".formatted(name, relationship, birthDate, gender, allergyField, pregnantOrNursing)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.profileId");
	}

	private void inviteAndAccept(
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
	}

	private static DurSafetyBundle emptyDurBundle() {
		return new DurSafetyBundle(
				List.of(), List.of(), List.of(), List.of(),
				List.of(), List.of(), List.of(), List.of()
		);
	}

	private static MfdsDurItem durSingleRule(
			String itemSeq,
			String typeName,
			String prohbtContent,
			String effectName
	) {
		return new MfdsDurItem(
				itemSeq, "테스트약품", "테스트제약(주)", typeName, "INGR01", "아세트아미노펜",
				prohbtContent, null, null, null,
				null, null, "DUR01", effectName, null, null, "20240101"
		);
	}

	private static MfdsDurItem durConcomitant(
			String itemSeq,
			String itemName,
			String mixtureItemSeq,
			String mixtureItemName,
			String prohbtContent
	) {
		return new MfdsDurItem(
				itemSeq, itemName, "테스트제약(주)", "병용금기", "INGR01", "테스트성분",
				prohbtContent, null, mixtureItemSeq, mixtureItemName,
				"MIX_INGR01", "상대성분", "DUR_CON_01", null, null, null, "20240101"
		);
	}

	private static String readString(MvcResult result, String jsonPathExpr) throws Exception {
		String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		return JsonPath.read(content, jsonPathExpr);
	}

	private static Long readLong(MvcResult result, String jsonPathExpr) throws Exception {
		String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		Number number = JsonPath.read(content, jsonPathExpr);
		return number.longValue();
	}
}
