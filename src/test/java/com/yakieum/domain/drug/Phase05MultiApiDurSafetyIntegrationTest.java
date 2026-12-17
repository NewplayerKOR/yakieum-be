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
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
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
 * TASK-P05-QA-01 다중 식약처 OpenAPI(허가정보·e약은요·DUR 8종) 통합 검색, 하이브리드 동기화,
 * 임부·수유부 금기, 활성 약물 병용금기·효능군중복, 다건 사전 점검(dur-check) 및 상담 안내 문구 포함을 검증하는 통합 테스트 클래스이다.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase05MultiApiDurSafetyIntegrationTest {

	private static final String CONSULTATION_PHRASE = "담당 의사 또는 약사";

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

	// 외부 식약처 3종 API와 Redis를 모킹해 정상 응답, 부분 장애 폴백, 6시간 검색 캐시 HIT 및 Redis Fail-Open을 결정적으로 재현한다.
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

	/**
	 * 통합 검색 필터(ALL/ETC/OTC, includeCanceled), 로컬 HYBRID 캐시 병합, Redis 6시간 캐시 HIT,
	 * Redis 장애 시 Fail-Open 및 잘못된 필터 입력(400)을 검증한다.
	 */
	@Test
	@DisplayName("시나리오 1: 통합 검색 필터(ALL/ETC/OTC, includeCanceled), 로컬 HYBRID 병합, Redis 6h 캐시 HIT·fail-open 및 입력 검증")
	void integratedSearchFilteringHybridEnrichmentRedisCacheAndValidation() throws Exception {
		String accessToken = signupAndGetAccessToken("search_qa@yakieum.com", "검색테스터");

		// 1단계: 일반의약품 1건(202106092)을 먼저 상세 동기화해 로컬 HYBRID 캐시(e약은요+허가정보)를 생성한다.
		when(mfdsPermitClient.findPermitDetailByItemSeq("202106092")).thenReturn(Optional.of(
				permitDetail("202106092", "타이레놀정500밀리그람", "켄뷰코리아판매유한회사", "일반의약품",
						"흰색의 장방형 필름코팅정제", "아세트아미노펜", "정상", "<DOC/>", "<DOC/>", "<DOC/>", null)
		));
		when(mfdsEasyDrugClient.findByItemSeq("202106092")).thenReturn(Optional.of(
				easyDrugItem("202106092", "타이레놀정500밀리그람", "켄뷰코리아판매유한회사",
						"<p>해열 및 진통에 사용합니다.</p>", "<p>1일 3회 복용</p>", null,
						"<p>과량 복용 금지</p>", "<p>음주 피함</p>", "<p>발진</p>", "실온 보관",
						"https://nedrug.mfds.go.kr/easy-tylenol.jpg")
		));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("202106092")).thenReturn(emptyDurBundle());

		mockMvc.perform(get("/api/v1/drugs/202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dataSource").value("HYBRID"))
				.andExpect(jsonPath("$.data.efcyQesitm").value("해열 및 진통에 사용합니다."));

		// 2단계: 전문의약품(200410090), 일반의약품(202106092), 취하 품목(201099999) 3건의 허가목록 응답을 스텁한다.
		List<MfdsPermitListItem> permitSearchItems = List.of(
				permitListItem("200410090", "리피토정10밀리그램", "비아트리스코리아(주)", "전문의약품",
						"https://nedrug.mfds.go.kr/lipitor.jpg", "정상", "Atorvastatin Calcium Trihydrate"),
				permitListItem("202106092", "타이레놀정500밀리그람", "켄뷰코리아판매유한회사", "일반의약품",
						"https://nedrug.mfds.go.kr/permit-tylenol.jpg", "정상", "Acetaminophen"),
				permitListItem("201099999", "구버전해열정(취하)", "구제약사", "일반의약품",
						"", "취하", "Acetaminophen")
		);
		when(mfdsPermitClient.searchPermitList(eq("통합약"), isNull(), eq(1), eq(20)))
				.thenReturn(new MfdsPageResult<>(3, permitSearchItems));

		// ALL + includeCanceled=false 조건에서는 취하 품목을 제외하고 202106092에 로컬 HYBRID 캐시 본문을 병합한다.
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "통합약")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.content.length()").value(2))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.content[0].etcOtcName").value("전문의약품"))
				.andExpect(jsonPath("$.data.content[0].dataSource").value("PERMIT_INFO"))
				.andExpect(jsonPath("$.data.content[0].itemImageUrl").value("https://nedrug.mfds.go.kr/lipitor.jpg"))
				.andExpect(jsonPath("$.data.content[1].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.content[1].dataSource").value("HYBRID"))
				.andExpect(jsonPath("$.data.content[1].chart").value("흰색의 장방형 필름코팅정제"))
				.andExpect(jsonPath("$.data.content[1].efcyQesitm").value("해열 및 진통에 사용합니다."));

		// Redis 검색 캐시(TTL 6시간)가 기록되고 동일 재요청 시 외부 API를 재호출하지 않는지(HIT) 검증한다.
		String expectedCacheKey = "drug:search:통합약:ALL:false:0:20";
		assertThat(inMemoryRedisCache).containsKey(expectedCacheKey);
		verify(valueOperations).set(eq(expectedCacheKey), anyString(), eq(Duration.ofHours(6)));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "통합약")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2));
		verify(mfdsPermitClient, times(1)).searchPermitList(eq("통합약"), isNull(), eq(1), eq(20));

		// 3단계: ETC 필터 적용 시 전문의약품 1건만 반환하는지 확인한다.
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "통합약")
						.param("etcOtc", "ETC")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.content[0].etcOtcName").value("전문의약품"));

		// 4단계: OTC + includeCanceled=true 조건에서는 정상 일반의약품과 취하 품목을 함께 반환한다.
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "통합약")
						.param("etcOtc", "OTC")
						.param("includeCanceled", "true")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalElements").value(2))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.content[1].itemSeq").value("201099999"));

		// 5단계: Redis 조회 중 예외가 발생해도 Fail-Open으로 OpenAPI 검색이 정상 동작하는지 확인한다.
		when(valueOperations.get(anyString())).thenThrow(new RuntimeException("Redis connection timeout"));
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "통합약")
						.param("etcOtc", "ETC")
						.param("page", "0")
						.param("size", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("200410090"));

		// 6단계: 허용되지 않은 etcOtc 필터 전달 시 400 COMMON_INVALID_INPUT을 반환한다.
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("keyword", "통합약")
						.param("etcOtc", "HERBAL"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));
	}

	/**
	 * 전문의약품(PERMIT_INFO) XML 섹션 파싱·이미지 폴백·임부금기 DANGER 판정,
	 * DUR 외부 API 부분 장애 시 본문 상세 조회 폴백 및 프로필 임부 플래그 해제 시 경고 소멸을 검증한다.
	 */
	@Test
	@DisplayName("시나리오 2: 전문의약품(PERMIT_INFO) XML 파싱·DUR 병렬 동기화, 임부금기 DANGER 판정 및 프로필 수정 해제, DUR 부분 실패 폴백")
	void rxPermitSyncPregnantTabooDangerToggleAndPartialDurFallback() throws Exception {
		String accessToken = signupAndGetAccessToken("rx_preg@yakieum.com", "임부보호자");

		// 1단계: pregnantOrNursing=true로 설정한 임부·수유부 프로필을 생성한다.
		MvcResult createProfileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "예비맘",
								  "relationship": "SPOUSE",
								  "birthDate": "1993-06-15",
								  "gender": "FEMALE",
								  "pregnantOrNursing": true,
								  "allergyMemo": "페니실린"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.pregnantOrNursing").value(true))
				.andReturn();
		Long pregnantProfileId = readLong(createProfileResult, "$.data.profileId");

		// 2단계: e약은요가 없는 전문의약품(200410090)의 허가상세 XML, 허가목록 이미지 폴백, DUR 임부금기 응답을 스텁한다.
		String eeXml = "<DOC title=\"효능효과\"><SECTION title=\"효능효과\"><ARTICLE title=\"\"><PARAGRAPH>원발성 고콜레스테롤혈증 치료</PARAGRAPH></ARTICLE></SECTION></DOC>";
		String udXml = "<DOC title=\"용법용량\"><SECTION title=\"용법용량\"><ARTICLE title=\"\"><PARAGRAPH>1일 1회 10mg 투여</PARAGRAPH></ARTICLE></SECTION></DOC>";
		String nbXml = """
				<DOC title="사용상의주의사항">
				  <SECTION title="사용상의주의사항">
				    <ARTICLE title="1. 경고"><PARAGRAPH>근육병증 주의</PARAGRAPH></ARTICLE>
				    <ARTICLE title="4. 상호작용"><PARAGRAPH>케토코나졸과 병용 시 혈중 농도 상승</PARAGRAPH></ARTICLE>
				    <ARTICLE title="5. 이상반응"><PARAGRAPH>두통 및 소화불량 보고</PARAGRAPH></ARTICLE>
				  </SECTION>
				</DOC>
				""";
		when(mfdsPermitClient.findPermitDetailByItemSeq("200410090")).thenReturn(Optional.of(
				permitDetail("200410090", "리피토정10밀리그램(아토르바스타틴칼슘삼수화물)", "비아트리스코리아(주)",
						"전문의약품", "흰색의 타원형 필름코팅정", "[M215219]아토르바스타틴칼슘삼수화물",
						"정상", eeXml, udXml, nbXml, null)
		));
		when(mfdsEasyDrugClient.findByItemSeq("200410090")).thenReturn(Optional.empty());
		when(mfdsPermitClient.searchPermitList(isNull(), eq("200410090"), eq(1), eq(1)))
				.thenReturn(new MfdsPageResult<>(1, List.of(
						permitListItem("200410090", "리피토정10밀리그램", "비아트리스코리아(주)", "전문의약품",
								"https://nedrug.mfds.go.kr/lipitor-fallback.jpg", "정상", "Atorvastatin")
				)));

		DurSafetyBundle lipitorDur = new DurSafetyBundle(
				List.of(durItem("200410090", "리피토정10밀리그램", "병용금기", "근육병증",
						"199201802", "코모졸크림(케토코나졸)", null, null)),
				List.of(),
				List.of(durItem("200410090", "리피토정10밀리그램", "임부금기", "임부에 대한 안전성 미확립.",
						null, null, null, null)),
				List.of(),
				List.of(),
				List.of(),
				List.of(durItem("200410090", "리피토정10밀리그램", "효능군중복", null,
						null, null, "2660", "지질저하제")),
				List.of()
		);
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("200410090")).thenReturn(lipitorDur);

		// 3단계: 상세 조회 시 PERMIT_INFO XML 평문·섹션 추출, 이미지 폴백, 임부금기 DANGER 및 상담 안내 문구 노출을 검증한다.
		mockMvc.perform(get("/api/v1/drugs/200410090")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("profileId", String.valueOf(pregnantProfileId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemSeq").value("200410090"))
				.andExpect(jsonPath("$.data.etcOtcName").value("전문의약품"))
				.andExpect(jsonPath("$.data.dataSource").value("PERMIT_INFO"))
				.andExpect(jsonPath("$.data.cancelName").value("정상"))
				.andExpect(jsonPath("$.data.itemImageUrl").value("https://nedrug.mfds.go.kr/lipitor-fallback.jpg"))
				.andExpect(jsonPath("$.data.efcyQesitm").value(org.hamcrest.Matchers.containsString("원발성 고콜레스테롤혈증")))
				.andExpect(jsonPath("$.data.useMethodQesitm").value(org.hamcrest.Matchers.containsString("1일 1회 10mg")))
				.andExpect(jsonPath("$.data.atpnWarnQesitm").value(org.hamcrest.Matchers.containsString("근육병증 주의")))
				.andExpect(jsonPath("$.data.intrcQesitm").value(org.hamcrest.Matchers.containsString("케토코나졸")))
				.andExpect(jsonPath("$.data.seQesitm").value(org.hamcrest.Matchers.containsString("두통 및 소화불량")))
				.andExpect(jsonPath("$.data.durSummary.hasPregnancyTaboo").value(true))
				.andExpect(jsonPath("$.data.durSummary.efficacyGroupName").value("지질저하제"))
				.andExpect(jsonPath("$.data.durSummary.pregnancyTabooContent").value("임부에 대한 안전성 미확립."))
				.andExpect(jsonPath("$.data.consultationNotice").value(org.hamcrest.Matchers.containsString(CONSULTATION_PHRASE)))
				.andExpect(jsonPath("$.data.warnings[0].type").value("PREGNANCY_CONTRAINDICATION"))
				.andExpect(jsonPath("$.data.warnings[0].severity").value("DANGER"))
				.andExpect(jsonPath("$.data.warnings[0].message").value(org.hamcrest.Matchers.containsString("임부에 대한 안전성 미확립")))
				.andExpect(jsonPath("$.data.warnings[0].message").value(org.hamcrest.Matchers.containsString(CONSULTATION_PHRASE)));

		assertThat(drugCacheRepository.findByItemSeq("200410090")).isPresent();
		assertThat(drugDurCacheRepository.findByItemSeq("200410090")).isPresent();

		// 4단계: DUR 외부 API만 장애를 일으켜도 e약은요+허가정보 HYBRID 상세 조회는 200 OK로 폴백하는지 검증한다.
		when(mfdsPermitClient.findPermitDetailByItemSeq("202106092")).thenReturn(Optional.of(
				permitDetail("202106092", "타이레놀정500밀리그람", "켄뷰코리아판매유한회사", "일반의약품",
						"흰색의 장방형 필름코팅정제", "아세트아미노펜", "정상", "<DOC/>", "<DOC/>", "<DOC/>", null)
		));
		when(mfdsEasyDrugClient.findByItemSeq("202106092")).thenReturn(Optional.of(
				easyDrugItem("202106092", "타이레놀정500밀리그람", "켄뷰코리아판매유한회사",
						"<p>감기로 인한 발열 및 동통 완화</p>", "<p>물과 함께 복용</p>", null,
						null, null, null, null, "https://nedrug.mfds.go.kr/tylenol.jpg")
		));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("202106092"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		mockMvc.perform(get("/api/v1/drugs/202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("profileId", String.valueOf(pregnantProfileId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dataSource").value("HYBRID"))
				.andExpect(jsonPath("$.data.efcyQesitm").value("감기로 인한 발열 및 동통 완화"))
				.andExpect(jsonPath("$.data.durSummary").isEmpty())
				.andExpect(jsonPath("$.data.warnings").isEmpty());

		// 5단계: 프로필의 pregnantOrNursing을 false로 변경하면 임부금기 경고가 즉시 해제되는지 검증한다.
		mockMvc.perform(patch("/api/v1/profiles/{profileId}", pregnantProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "pregnantOrNursing": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pregnantOrNursing").value(false));

		mockMvc.perform(get("/api/v1/drugs/200410090")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.param("profileId", String.valueOf(pregnantProfileId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.warnings").isEmpty())
				.andExpect(jsonPath("$.data.consultationNotice").value(org.hamcrest.Matchers.containsString(CONSULTATION_PHRASE)));
	}

	/**
	 * 활성 복용 약물과 신규 후보군 간 병용금기·효능군중복 교차검사, Soft Delete 비활성 약물 제외,
	 * VIEWER·외부인 RBAC 경계, 20건 입력 한도(400), 미존재 품목(404)·외부 장애(502) 시 DUR 캐시 미오염을 검증한다.
	 */
	@Test
	@DisplayName("시나리오 3: 활성 약물 병용금기/효능군중복 교차검사, 다건 dur-check API, 비활성 약물 제외, RBAC(VIEWER/타인 403) 및 입력·404 예외")
	void activeMedicationsAndBatchDurCheckCrossValidationRbacAndErrors() throws Exception {
		String ownerToken = signupAndGetAccessToken("dur_owner@yakieum.com", "복약소유자");
		String viewerToken = signupAndGetAccessToken("dur_viewer@yakieum.com", "열람보호자");
		String outsiderToken = signupAndGetAccessToken("dur_outsider@yakieum.com", "외부인");

		// 1단계: 고령·임부·알레르기 복합 위험 프로필을 생성하고 VIEWER 보호자를 공유 연결한다.
		MvcResult profileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "복합점검대상",
								  "relationship": "PARENT",
								  "birthDate": "1950-03-01",
								  "gender": "FEMALE",
								  "pregnantOrNursing": true,
								  "allergyMemo": "아토르바스타틴"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long profileId = readLong(profileResult, "$.data.profileId");

		MvcResult inviteResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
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
		String inviteCode = JsonPath.read(inviteResult.getResponse().getContentAsString(), "$.data.inviteCode");
		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode)))
				.andExpect(status().isOk());

		// 2단계: 교차검사 대상 4종 약물(리피토, 케토코나졸, 크레스토, 중단약 시클로스포린)의 허가·DUR 응답을 스텁한다.
		stubPermitAndDurDrug("200410090", "리피토정10밀리그램", "전문의약품", "아토르바스타틴칼슘삼수화물",
				new DurSafetyBundle(
						List.of(durItem("200410090", "리피토정10밀리그램", "병용금기", "근육병증 위험 증가",
								"199201802", "코모졸크림(케토코나졸)", null, null)),
						List.of(),
						List.of(durItem("200410090", "리피토정10밀리그램", "임부금기", "임부에 대한 안전성 미확립.",
								null, null, null, null)),
						List.of(),
						List.of(),
						List.of(durItem("200410090", "리피토정10밀리그램", "노인주의", "고령자 근육이상 모니터링",
								null, null, null, null)),
						List.of(durItem("200410090", "리피토정10밀리그램", "효능군중복", null,
								null, null, "2660", "지질저하제")),
						List.of()
				));
		stubPermitAndDurDrug("199201802", "코모졸크림(케토코나졸)", "일반의약품", "케토코나졸",
				new DurSafetyBundle(
						List.of(durItem("199201802", "코모졸크림(케토코나졸)", "병용금기", "근육병증 위험 증가",
								"200410090", "리피토정10밀리그램", null, null)),
						List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()
				));
		stubPermitAndDurDrug("200210097", "크레스토정10밀리그램", "전문의약품", "로수바스타틴칼슘",
				new DurSafetyBundle(
						List.of(),
						List.of(),
						List.of(),
						List.of(durItem("200210097", "크레스토정10밀리그램", "용량주의", "1일 최대 용량 준수",
								null, null, null, null)),
						List.of(),
						List.of(),
						List.of(durItem("200210097", "크레스토정10밀리그램", "효능군중복", null,
								null, null, "2660", "지질저하제")),
						List.of()
				));
		stubPermitAndDurDrug("209900001", "시클로스포린캡슐(중단약)", "전문의약품", "시클로스포린",
				new DurSafetyBundle(
						List.of(durItem("209900001", "시클로스포린캡슐(중단약)", "병용금기", "횡문근융해증 위험",
								"200410090", "리피토정10밀리그램", null, null)),
						List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()
				));

		// 3단계: 활성 약물(199201802)을 유지하고, 중단 약물(209900001)은 Soft Delete해 비활성 약물이 충돌 계산에서 빠지는지 준비한다.
		MvcResult activeMedResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeq": "199201802",
								  "displayName": "코모졸크림",
								  "dosageAmount": 1.0,
								  "dosageUnit": "OTHER",
								  "totalQuantity": 10.0,
								  "remainingQuantity": 10.0
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.drugInfo.etcOtcName").value("일반의약품"))
				.andReturn();
		Long activeKetoconazoleMedId = readLong(activeMedResult, "$.data.medicationId");

		MvcResult inactiveMedResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeq": "209900001",
								  "displayName": "과거중단약",
								  "dosageAmount": 1.0,
								  "dosageUnit": "CAPSULE"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long inactiveMedId = readLong(inactiveMedResult, "$.data.medicationId");

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, inactiveMedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());

		// 4단계: includeActiveMedications=true 다건 점검 시 활성 약물 병용금기, 후보 간 효능군중복,
		// 프로필 기반 3종 경고(임부·알레르기·노인주의)가 집계되고 Soft Delete된 중단약(209900001)은 제외되는지 검증한다.
		MvcResult batchCheckResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["200410090", "200210097"],
								  "includeActiveMedications": true
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileId").value(profileId))
				.andExpect(jsonPath("$.data.checkedCount").value(2))
				.andExpect(jsonPath("$.data.activeMedicationCount").value(1))
				.andExpect(jsonPath("$.data.hasDangerWarning").value(true))
				.andExpect(jsonPath("$.data.hasWarning").value(true))
				.andExpect(jsonPath("$.data.consultationNotice").value(org.hamcrest.Matchers.containsString(CONSULTATION_PHRASE)))
				.andReturn();

		String batchBody = batchCheckResult.getResponse().getContentAsString();
		List<String> conflictTypes = JsonPath.read(batchBody, "$.data.conflicts[*].type");
		assertThat(conflictTypes).containsExactlyInAnyOrder("CONCOMITANT_CONTRAINDICATION", "EFFICACY_DUPLICATION");

		List<String> conflictTargetSeqs = JsonPath.read(batchBody, "$.data.conflicts[*].targetItemSeq");
		assertThat(conflictTargetSeqs).doesNotContain("209900001");

		List<String> lipitorWarningTypes = JsonPath.read(batchBody, "$.data.items[0].warnings[*].type");
		assertThat(lipitorWarningTypes).contains(
				"PREGNANCY_CONTRAINDICATION",
				"ALLERGY_CONTRAINDICATION",
				"AGE_CAUTION",
				"CONCOMITANT_CONTRAINDICATION",
				"EFFICACY_DUPLICATION"
		);

		List<String> allWarningMessages = JsonPath.read(batchBody, "$.data.items[*].warnings[*].message");
		assertThat(allWarningMessages).isNotEmpty()
				.allSatisfy(msg -> assertThat(msg).contains(CONSULTATION_PHRASE));

		List<Map<String, Object>> activeConflicts = JsonPath.read(
				batchBody,
				"$.data.conflicts[?(@.existingMedication == true)]"
		);
		assertThat(activeConflicts).hasSize(1);
		assertThat(((Number) activeConflicts.getFirst().get("targetMedicationId")).longValue())
				.isEqualTo(activeKetoconazoleMedId);

		// 5단계: includeActiveMedications=false 조건에서는 기존 복용 약물을 제외하고 신규 후보 간 효능군중복만 보고한다.
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["200410090", "200210097"],
								  "includeActiveMedications": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.activeMedicationCount").value(0))
				.andExpect(jsonPath("$.data.conflicts.length()").value(1))
				.andExpect(jsonPath("$.data.conflicts[0].type").value("EFFICACY_DUPLICATION"))
				.andExpect(jsonPath("$.data.conflicts[0].existingMedication").value(false));

		// 6단계: VIEWER 보호자는 읽기 성격의 dur-check를 허용(200)하고 무권한 외부인은 403으로 차단한다.
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["200410090"]
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.conflicts[0].type").value("CONCOMITANT_CONTRAINDICATION"));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["200410090"]
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// 7단계: 20건 상한 초과(400), 미존재 품목(404), 외부 API 오류(502)를 검증하며 실패 품목의 DUR 캐시가 오염되지 않음을 확인한다.
		List<String> twentyOneSeqs = IntStream.rangeClosed(1, 21)
				.mapToObj(i -> "\"2004100" + String.format("%02d", i) + "\"")
				.toList();
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"itemSeqs\":[" + String.join(",", twentyOneSeqs) + "]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		when(mfdsPermitClient.findPermitDetailByItemSeq("999999999")).thenReturn(Optional.empty());
		when(mfdsEasyDrugClient.findByItemSeq("999999999")).thenReturn(Optional.empty());
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("999999999")).thenReturn(emptyDurBundle());
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["999999999"]
								}
								"""))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value(ErrorCode.DRUG_NOT_FOUND.getCode()));
		assertThat(drugDurCacheRepository.findByItemSeq("999999999")).isEmpty();

		when(mfdsPermitClient.findPermitDetailByItemSeq("999999998"))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsEasyDrugClient.findByItemSeq("999999998")).thenReturn(Optional.empty());
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("999999998")).thenReturn(emptyDurBundle());
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/dur-check", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeqs": ["999999998"]
								}
								"""))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value(ErrorCode.DRUG_EXTERNAL_API_ERROR.getCode()));
		assertThat(drugDurCacheRepository.findByItemSeq("999999998")).isEmpty();
	}

	private void stubPermitAndDurDrug(
			String itemSeq,
			String itemName,
			String etcOtcCode,
			String mainIngredient,
			DurSafetyBundle durBundle
	) {
		when(mfdsPermitClient.findPermitDetailByItemSeq(itemSeq)).thenReturn(Optional.of(
				permitDetail(itemSeq, itemName, "테스트제약(주)", etcOtcCode,
						"정제", mainIngredient, "정상", "<DOC/>", "<DOC/>", "<DOC/>", null)
		));
		when(mfdsEasyDrugClient.findByItemSeq(itemSeq)).thenReturn(Optional.empty());
		when(mfdsPermitClient.searchPermitList(isNull(), eq(itemSeq), anyInt(), anyInt()))
				.thenReturn(MfdsPageResult.empty());
		when(mfdsDurClient.fetchSafetyBundleByItemSeq(itemSeq)).thenReturn(durBundle);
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
		return JsonPath.read(result.getResponse().getContentAsString(), "$.data.accessToken");
	}

	private Long readLong(MvcResult result, String path) throws Exception {
		Number number = JsonPath.read(result.getResponse().getContentAsString(), path);
		return number.longValue();
	}

	private static MfdsPermitListItem permitListItem(
			String itemSeq,
			String itemName,
			String entpName,
			String spcltyPblc,
			String bigPrdtImgUrl,
			String cancelName,
			String itemIngrName
	) {
		return new MfdsPermitListItem(
				itemSeq, itemName, entpName, spcltyPblc, bigPrdtImgUrl,
				cancelName, itemIngrName, "[02180]동맥경화용제", "20240101"
		);
	}

	private static MfdsPermitDetailItem permitDetail(
			String itemSeq,
			String itemName,
			String entpName,
			String etcOtcCode,
			String chart,
			String mainItemIngr,
			String cancelName,
			String eeDocData,
			String udDocData,
			String nbDocData,
			String pnDocData
	) {
		return new MfdsPermitDetailItem(
				itemSeq, itemName, entpName, etcOtcCode, chart, mainItemIngr, cancelName,
				"기밀용기, 실온보관", eeDocData, udDocData, nbDocData, pnDocData, "제조일로부터 36개월"
		);
	}

	private static MfdsDrugItem easyDrugItem(
			String itemSeq,
			String itemName,
			String entpName,
			String efcyQesitm,
			String useMethodQesitm,
			String atpnWarnQesitm,
			String atpnQesitm,
			String intrcQesitm,
			String seQesitm,
			String depositMethodQesitm,
			String itemImage
	) {
		return new MfdsDrugItem(
				entpName, itemName, itemSeq, efcyQesitm, useMethodQesitm, atpnWarnQesitm,
				atpnQesitm, intrcQesitm, seQesitm, depositMethodQesitm,
				"20240101", "20240601", itemImage
		);
	}

	private static MfdsDurItem durItem(
			String itemSeq,
			String itemName,
			String typeName,
			String prohbtContent,
			String mixtureItemSeq,
			String mixtureItemName,
			String durSeq,
			String effectName
	) {
		return new MfdsDurItem(
				itemSeq, itemName, "테스트제약(주)", typeName, "INGR01", "테스트성분",
				prohbtContent, null, mixtureItemSeq, mixtureItemName,
				null, null, durSeq, effectName, null, null, "20240101"
		);
	}

	private static DurSafetyBundle emptyDurBundle() {
		return new DurSafetyBundle(
				List.of(), List.of(), List.of(), List.of(),
				List.of(), List.of(), List.of(), List.of()
		);
	}
}
