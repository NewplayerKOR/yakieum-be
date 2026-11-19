package com.phillog.domain.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.phillog.domain.drug.client.MfdsDurClient;
import com.phillog.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.phillog.domain.drug.client.MfdsEasyDrugApiResponse.MfdsDrugItem;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsPermitClient;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitDetailItem;
import com.phillog.domain.drug.client.MfdsPermitModels.MfdsPermitListItem;
import com.phillog.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.drug.repository.DrugDurCacheRepository;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P03-QA-01: 식약처 공공데이터 Mock 격리, 하이브리드 스케줄 및 복약 체크·수량 증감 엔드투엔드 통합 QA 검증 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class DrugMedicationScheduleIntakeIntegrationTest {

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
	private DrugCacheRepository drugCacheRepository;

	@Autowired
	private DrugDurCacheRepository drugDurCacheRepository;

	@Autowired
	private MedicationRepository medicationRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@MockitoBean
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	@MockitoBean
	private MfdsPermitClient mfdsPermitClient;

	@MockitoBean
	private MfdsDurClient mfdsDurClient;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	private final Map<Long, String> inMemoryRefreshTokenStore = new ConcurrentHashMap<>();
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext)
				.apply(springSecurity())
				.defaultResponseCharacterEncoding(StandardCharsets.UTF_8)
				.build();

		notificationLogRepository.deleteAll();
		intakeLogRepository.deleteAll();
		intakeScheduleRepository.deleteAll();
		medicationRepository.deleteAll();
		drugDurCacheRepository.deleteAll();
		drugCacheRepository.deleteAll();
		profileShareRepository.deleteAll();
		profileRepository.deleteAll();
		userRepository.deleteAll();
		inMemoryRefreshTokenStore.clear();
		reset(mfdsEasyDrugClient, mfdsPermitClient, mfdsDurClient);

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
	}

	@Test
	@DisplayName("식약처 OpenAPI 격리 검증: 정상 응답 로컬 캐싱(JSONB), Fresh 캐시 Hit 외부 미호출, Stale 캐시 장애 폴백 및 미캐싱 502 예외 응답 검증")
	void mfdsOpenApiCachingStaleFallbackAndFailureIsolation() throws Exception {
		String ownerToken = signupAndGetAccessToken("drug_qa@phillog.com", "김검증");

		// 고령자(SENIOR) + 알레르기 메모가 설정된 부모님 프로필 생성
		MvcResult seniorProfileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "어머니",
								  "relationship": "PARENT",
								  "birthDate": "1950-05-10",
								  "gender": "FEMALE",
								  "allergyMemo": "아세트아미노펜 과민반응 이력, 페니실린 알레르기"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.ageGroupWarningTarget").value("SENIOR"))
				.andReturn();
		Long seniorProfileId = readLong(seniorProfileResult, "$.data.profileId");

		MfdsPermitListItem tylenolPermitItem = new MfdsPermitListItem(
				"202106092",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"(주)한국얀센",
				"일반의약품",
				"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/202106092",
				"정상",
				"아세트아미노펜",
				null,
				null
		);
		MfdsPermitDetailItem tylenolPermitDetail = new MfdsPermitDetailItem(
				"202106092",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"(주)한국얀센",
				"일반의약품",
				"흰색의 장방형 정제",
				"아세트아미노펜 500mg",
				"정상",
				"기밀용기, 실온보관",
				null,
				null,
				null,
				"<DOC><SECTION><ARTICLE><PARAGRAPH>음주 주의</PARAGRAPH></ARTICLE></SECTION></DOC>",
				null
		);
		MfdsDrugItem tylenolExternalItem = new MfdsDrugItem(
				"(주)한국얀센",
				"타이레놀정500밀리그람(아세트아미노펜)",
				"202106092",
				"<p>감기로 인한 발열 및 통증, 두통</p>",
				"<p>1회 1~2정씩 1일 3~4회 복용</p>",
				"<p>매일 세잔 이상 정기적으로 술을 마시는 사람이 아세트아미노펜을 복용할 경우 간손상이 유발될 수 있습니다.</p>",
				"<p>고령자 및 소아는 복용 시 의사 또는 약사와 상의하십시오.</p>",
				"<p>다른 해열진통제와 병용하지 마십시오.</p>",
				"<p>발진, 구역, 구토</p>",
				"<p>기밀용기, 실온(1~30℃)보관</p>",
				"2021-08-01",
				"2025-01-15",
				"https://nedrug.mfds.go.kr/pbp/cmn/itemImageDownload/202106092"
		);

		when(mfdsPermitClient.searchPermitList(eq("타이레놀"), eq(null), eq(1), eq(10)))
				.thenReturn(new MfdsPageResult<>(1, List.of(tylenolPermitItem)));
		when(mfdsPermitClient.findPermitDetailByItemSeq("202106092"))
				.thenReturn(Optional.of(tylenolPermitDetail));
		when(mfdsEasyDrugClient.findByItemSeq("202106092"))
				.thenReturn(Optional.of(tylenolExternalItem));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("202106092"))
				.thenReturn(new DurSafetyBundle(
						List.of(), List.of(), List.of(), List.of(),
						List.of(), List.of(), List.of(), List.of()
				));

		// 1. 허가목록 검색 -> 전문/일반 구분과 함께 반환 후 상세 조회 시 허가상세+e약은요+DUR 병렬 Upsert 저장(HYBRID)
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("keyword", "타이레놀")
						.param("page", "0")
						.param("size", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.content[0].itemName").value("타이레놀정500밀리그람(아세트아미노펜)"))
				.andExpect(jsonPath("$.data.content[0].etcOtcName").value("일반의약품"));

		mockMvc.perform(get("/api/v1/drugs/{itemSeq}", "202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("profileId", String.valueOf(seniorProfileId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.dataSource").value("HYBRID"))
				.andExpect(jsonPath("$.data.warnings.length()").value(2))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andExpect(jsonPath("$.data.warnings[1].type").value("ALLERGY_CONTRAINDICATION"));

		DrugCache savedCache = drugCacheRepository.findByItemSeq("202106092").orElseThrow();
		assertThat(savedCache.getDataSource()).isEqualTo(DrugDataSource.HYBRID);
		assertThat(savedCache.getRawPayload()).containsEntry("itemSeq", "202106092");
		assertThat(savedCache.getPermitRawPayload()).containsEntry("ITEM_SEQ", "202106092");
		assertThat(savedCache.getAtpnQesitm()).doesNotContain("<p>");

		// 2. Fresh 캐시 Hit 검증 -> 외부 API 호출 없이 로컬 DB에서 즉시 반환하며 프로필 맞춤형 주의 배지(AGE_CAUTION, ALLERGY_CONTRAINDICATION) 생성
		reset(mfdsEasyDrugClient, mfdsPermitClient, mfdsDurClient);

		mockMvc.perform(get("/api/v1/drugs/{itemSeq}", "202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("profileId", String.valueOf(seniorProfileId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.warnings.length()").value(2))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andExpect(jsonPath("$.data.warnings[1].type").value("ALLERGY_CONTRAINDICATION"));

		verifyNoInteractions(mfdsEasyDrugClient, mfdsPermitClient, mfdsDurClient);

		// 3. 캐시 만료(Stale) 상태에서 외부 API 장애/타임아웃 발생 시 Stale 캐시 폴백(200 OK) 검증
		ReflectionTestUtils.setField(savedCache, "lastSyncedAt", OffsetDateTime.now().minusDays(30));
		drugCacheRepository.saveAndFlush(savedCache);

		when(mfdsPermitClient.searchPermitList(anyString(), any(), anyInt(), anyInt()))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsPermitClient.findPermitDetailByItemSeq(anyString()))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsEasyDrugClient.findByItemSeq(anyString()))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(mfdsDurClient.fetchSafetyBundleByItemSeq(anyString()))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));

		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("keyword", "타이레놀"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].itemSeq").value("202106092"));

		mockMvc.perform(get("/api/v1/drugs/{itemSeq}", "202106092")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("profileId", String.valueOf(seniorProfileId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.warnings.length()").value(2));

		// 4. 로컬 캐시가 전혀 없는 신규 검색어/품목코드 조회 중 외부 API 장애 발생 시 502 Bad Gateway (DRUG_EXTERNAL_API_ERROR) 반환 검증
		mockMvc.perform(get("/api/v1/drugs/search")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("keyword", "미캐싱신약"))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.DRUG_EXTERNAL_API_ERROR.getCode()));

		mockMvc.perform(get("/api/v1/drugs/{itemSeq}", "999999999")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.code").value(ErrorCode.DRUG_EXTERNAL_API_ERROR.getCode()));
	}

	@Test
	@DisplayName("하이브리드 스케줄(TIME_SLOT 식전/식후, EXACT_TIME, INTERVAL_HOURS) 및 IntakeLog 상태 전이(PENDING -> SNOOZED -> TAKEN -> 롤백 -> SKIPPED)·잔여 수량 차감/복원 통합 검증")
	void hybridSchedulesAndIntakeLogStateTransitionWithQuantitySync() throws Exception {
		String ownerToken = signupAndGetAccessToken("schedule_owner@phillog.com", "이소유");
		String editorToken = signupAndGetAccessToken("schedule_editor@phillog.com", "박보호");

		// 1. 프로필 생성 (아침 08:00, 점심 12:30, 저녁 18:30, 취침전 22:30 기준 시각)
		MvcResult profileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "아버지",
								  "relationship": "PARENT",
								  "birthDate": "1953-11-20",
								  "gender": "MALE",
								  "morningSlotTime": "08:00",
								  "lunchSlotTime": "12:30",
								  "dinnerSlotTime": "18:30",
								  "bedtimeSlotTime": "22:30",
								  "missedThresholdMinutes": 120
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long profileId = readLong(profileResult, "$.data.profileId");

		// 편집 보호자(CAREGIVER_EDITOR) 초대 및 수락
		inviteAndAccept(ownerToken, editorToken, profileId, "CAREGIVER_EDITOR");

		// 2. 식약처 연동 약물(1회 2정, 잔여 8정 -> 초기 lowStockWarning=false) 및 수기 영양제(1회 1캡슐, 잔여 3캡슐 -> 초기 lowStockWarning=true) 등록
		MfdsDrugItem aspirinItem = new MfdsDrugItem(
				"바이엘코리아",
				"바이엘아스피린정100밀리그램",
				"199900001",
				"혈전 생성 억제",
				"1일 1회복용",
				null,
				"고령자는 신중히 투여하십시오.",
				null,
				null,
				"실온보관",
				"1999-01-01",
				"2024-01-01",
				null
		);
		when(mfdsEasyDrugClient.findByItemSeq("199900001")).thenReturn(Optional.of(aspirinItem));

		MvcResult med1Result = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeq": "199900001",
								  "displayName": "아스피린(혈압약)",
								  "dosageAmount": 2.0,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 8.0,
								  "instructionsMemo": "충분한 물과 함께 복용"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.lowStockWarning").value(false))
				.andExpect(jsonPath("$.data.warnings[0].type").value("AGE_CAUTION"))
				.andReturn();
		Long med1Id = readLong(med1Result, "$.data.medicationId");

		MvcResult med2Result = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "루테인 오메가3",
								  "dosageAmount": 1.0,
								  "dosageUnit": "CAPSULE",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 3.0
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.drugInfo").doesNotExist())
				.andExpect(jsonPath("$.data.lowStockWarning").value(true))
				.andReturn();
		Long med2Id = readLong(med2Result, "$.data.medicationId");

		LocalDate today = LocalDate.now(SEOUL_ZONE);

		// 3. 하이브리드 스케줄 4종 생성 및 plannedTime 자동 산출 검증
		// (1) TIME_SLOT: MORNING(08:00) + BEFORE_MEAL(-30분) => 07:30:00
		MvcResult morningBeforeMealSchedule = mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "MORNING",
								  "mealTiming": "BEFORE_MEAL",
								  "startDate": "%s",
								  "alarmEnabled": true
								}
								""".formatted(med1Id, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.scheduleType").value("TIME_SLOT"))
				.andExpect(jsonPath("$.data.timeSlot").value("MORNING"))
				.andExpect(jsonPath("$.data.mealTiming").value("BEFORE_MEAL"))
				.andExpect(jsonPath("$.data.plannedTime").value("07:30:00"))
				.andReturn();
		Long morningScheduleId = readLong(morningBeforeMealSchedule, "$.data.scheduleId");

		// (2) TIME_SLOT: DINNER(18:30) + AFTER_MEAL(+30분) => 19:00:00
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "DINNER",
								  "mealTiming": "AFTER_MEAL",
								  "startDate": "%s",
								  "alarmEnabled": true
								}
								""".formatted(med2Id, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.plannedTime").value("19:00:00"));

		// (3) EXACT_TIME: customPlannedTime = 14:15 => 14:15:00
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "EXACT_TIME",
								  "mealTiming": "ANYTIME",
								  "customPlannedTime": "14:15",
								  "startDate": "%s",
								  "alarmEnabled": true
								}
								""".formatted(med2Id, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.scheduleType").value("EXACT_TIME"))
				.andExpect(jsonPath("$.data.plannedTime").value("14:15:00"));

		// (4) INTERVAL_HOURS: customPlannedTime = 06:00, intervalHours = 8 => 06:00:00
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "INTERVAL_HOURS",
								  "customPlannedTime": "06:00",
								  "intervalHours": 8,
								  "startDate": "%s",
								  "alarmEnabled": true
								}
								""".formatted(med2Id, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.scheduleType").value("INTERVAL_HOURS"))
				.andExpect(jsonPath("$.data.plannedTime").value("06:00:00"))
				.andExpect(jsonPath("$.data.intervalHours").value(8));

		// 4. 일자별 복약 체크리스트 조회 (시각 오름차순 정렬: 06:00, 07:30, 14:15, 19:00 및 요약 집계 검증)
		MvcResult checklistResult = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.totalCount").value(4))
				.andExpect(jsonPath("$.data.summary.pendingCount").value(4))
				.andExpect(jsonPath("$.data.logs.length()").value(4))
				.andExpect(jsonPath("$.data.logs[1].scheduleId").value(morningScheduleId))
				.andExpect(jsonPath("$.data.logs[1].status").value("PENDING"))
				.andReturn();

		Long morningLogId = readLong(checklistResult, "$.data.logs[1].logId");

		// 5. 상태 전이: PENDING -> SNOOZED (1~3회 성공, 4회차 400 INTAKE_SNOOZE_LIMIT_EXCEEDED 차단)
		for (int expectedSnoozeCount = 1; expectedSnoozeCount <= 3; expectedSnoozeCount++) {
			int snoozeMinutes = (expectedSnoozeCount == 2) ? 30 : 10;
			mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze", profileId, morningLogId)
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("""
									{
									  "snoozeMinutes": %d
									}
									""".formatted(snoozeMinutes)))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data.status").value("SNOOZED"))
					.andExpect(jsonPath("$.data.snoozeCount").value(expectedSnoozeCount))
					.andExpect(jsonPath("$.data.maxSnoozeCount").value(3))
					.andExpect(jsonPath("$.data.nextSnoozeAt").isNotEmpty());
		}

		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "snoozeMinutes": 10
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_SNOOZE_LIMIT_EXCEEDED.getCode()));

		// 6. 상태 전이: SNOOZED -> TAKEN (편집 보호자 대리 체크 기록, 약물 수량 8.0 -> 6.0 차감 및 lowStockWarning=true 활성화 검증)
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "note": "아침 식전 복용 확인"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("SNOOZED"))
				.andExpect(jsonPath("$.data.currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.checkedByUserName").value("박보호"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(6.0))
				.andExpect(jsonPath("$.data.lowStockWarning").value(true));

		// 중복 TAKEN 요청 시 400 INTAKE_INVALID_STATUS_TRANSITION 차단 및 수량 중복 차감 방지
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION.getCode()));

		// 약물 상세 조회에서도 잔여 수량 6.0 및 lowStockWarning=true 일치 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, med1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.remainingQuantity").value(6.0))
				.andExpect(jsonPath("$.data.lowStockWarning").value(true));

		// 7. 상태 전이: TAKEN -> PENDING (체크 취소 롤백 시 잔여 수량 6.0 -> 8.0 복원 및 lowStockWarning=false 복귀 확인)
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "PENDING"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.currentStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.checkedByUserId").doesNotExist())
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(8.0))
				.andExpect(jsonPath("$.data.lowStockWarning").value(false));

		// 8. 상태 전이: PENDING -> TAKEN(8.0 -> 6.0) -> SKIPPED(6.0 -> 8.0 복원) 검증
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(6.0));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "SKIPPED",
								  "note": "위장 속쓰림으로 건너뜀"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.currentStatus").value("SKIPPED"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(8.0))
				.andExpect(jsonPath("$.data.lowStockWarning").value(false));
	}

	@Test
	@DisplayName("실제 약물·스케줄·복약기록 엔드포인트에 대한 VIEWER 403 차단 및 스케줄 비활성화 시 TAKEN 이력 보존·PENDING 로그 정리 검증")
	void viewerWriteBlockAndDeactivationLogPreservation() throws Exception {
		String ownerToken = signupAndGetAccessToken("phase3_owner@phillog.com", "최소유");
		String viewerToken = signupAndGetAccessToken("phase3_viewer@phillog.com", "강열람");

		MvcResult profileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "할머니",
								  "relationship": "PARENT",
								  "birthDate": "1945-01-10",
								  "gender": "FEMALE"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long profileId = readLong(profileResult, "$.data.profileId");

		inviteAndAccept(ownerToken, viewerToken, profileId, "VIEWER");

		// 소유자가 약물 및 스케줄 2개(아침, 저녁) 등록
		MvcResult medResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "비타민D",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 60.0,
								  "remainingQuantity": 60.0
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long medicationId = readLong(medResult, "$.data.medicationId");

		LocalDate today = LocalDate.now(SEOUL_ZONE);

		MvcResult schedule1Result = mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "MORNING",
								  "mealTiming": "AFTER_MEAL",
								  "startDate": "%s"
								}
								""".formatted(medicationId, today)))
				.andExpect(status().isCreated())
				.andReturn();
		Long schedule1Id = readLong(schedule1Result, "$.data.scheduleId");

		MvcResult schedule2Result = mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "TIME_SLOT",
								  "timeSlot": "DINNER",
								  "mealTiming": "AFTER_MEAL",
								  "startDate": "%s"
								}
								""".formatted(medicationId, today)))
				.andExpect(status().isCreated())
				.andReturn();
		Long schedule2Id = readLong(schedule2Result, "$.data.scheduleId");

		// VIEWER는 약물/스케줄/복약 체크리스트 조회(GET)는 모두 200 OK 허용
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2));

		MvcResult checklistResult = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs.length()").value(2))
				.andReturn();
		Long log1Id = readLong(checklistResult, "$.data.logs[0].logId");

		// VIEWER가 실제 약물 등록/수정/삭제, 스케줄 등록/수정/삭제, 복약 체크/Snooze 시도 시 모두 403 FORBIDDEN 차단
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "무권한약물",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET"
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, medicationId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "remainingQuantity": 10.0
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, medicationId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "EXACT_TIME",
								  "customPlannedTime": "10:00",
								  "startDate": "%s"
								}
								""".formatted(medicationId, today)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/schedules/{scheduleId}", profileId, schedule1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "alarmEnabled": false
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/schedules/{scheduleId}", profileId, schedule1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, log1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze", profileId, log1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "snoozeMinutes": 10
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));

		// 소유자가 아침 복약 기록(log1Id)을 TAKEN으로 체크한 뒤, 아침 스케줄(schedule1Id)과 저녁 스케줄(schedule2Id)을 모두 비활성화(DELETE)
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, log1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/schedules/{scheduleId}", profileId, schedule1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/schedules/{scheduleId}", profileId, schedule2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk());

		// 비활성화 후 당일 체크리스트 조회 시: 아직 PENDING이던 저녁 로그는 정리되고, 이미 TAKEN인 아침 로그는 보존되어야 함
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.totalCount").value(1))
				.andExpect(jsonPath("$.data.summary.takenCount").value(1))
				.andExpect(jsonPath("$.data.logs.length()").value(1))
				.andExpect(jsonPath("$.data.logs[0].logId").value(log1Id))
				.andExpect(jsonPath("$.data.logs[0].status").value("TAKEN"));
	}

	@Test
	@DisplayName("Phase 06 통합: 스케줄 일괄 등록 원자적 롤백(1건 실패 시 전체 미저장)·다건 일괄 생성·VIEWER 403 권한 제어를 검증한다")
	void scheduleBatchCreateAtomicRollbackAndSuccess() throws Exception {
		String ownerToken = signupAndGetAccessToken("batch-owner@phillog.com", "일괄등록소유자");
		String viewerToken = signupAndGetAccessToken("batch-viewer@phillog.com", "조회자");

		MvcResult profileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "자녀",
								  "relationship": "CHILD"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long profileId = readLong(profileResult, "$.data.profileId");

		inviteAndAccept(ownerToken, viewerToken, profileId, "VIEWER");

		MvcResult medResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "코싹정",
								  "groupName": "비염약",
								  "dosageAmount": 1,
								  "dosageUnit": "TABLET"
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long medicationId = readLong(medResult, "$.data.medicationId");
		LocalDate today = LocalDate.now(SEOUL_ZONE);

		// 1. VIEWER 권한 차단 (403 PROFILE_ACCESS_DENIED)
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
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
								    }
								  ]
								}
								""".formatted(medicationId, today)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		// 2. 원자적 롤백: 1건 정상 + 2번째 약물 미존재(999999) 시 부분 저장 0건 보장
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
								      "medicationId": 999999,
								      "scheduleType": "TIME_SLOT",
								      "timeSlot": "DINNER",
								      "mealTiming": "AFTER_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(medicationId, today, today)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEDICATION_NOT_FOUND"));

		assertThat(intakeScheduleRepository.findAllWithMedicationByProfileId(profileId)).isEmpty();
		assertThat(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(profileId, today)).isEmpty();

		// 3. 정상 다건 일괄 등록 -> 스케줄 2건 및 당일 체크리스트 PENDING 2건 생성 + medicationGroupName 전파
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
								      "timeSlot": "DINNER",
								      "mealTiming": "AFTER_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(medicationId, today, medicationId, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.createdCount").value(2))
				.andExpect(jsonPath("$.data.schedules.length()").value(2))
				.andExpect(jsonPath("$.data.schedules[0].medicationGroupName").value("비염약"))
				.andExpect(jsonPath("$.data.schedules[1].medicationGroupName").value("비염약"));

		assertThat(intakeScheduleRepository.findAllWithMedicationByProfileId(profileId)).hasSize(2);
		assertThat(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(profileId, today)).hasSize(2);
	}

	@Test
	@DisplayName("TASK-P07-DEV-03: 오프라인 복약 체크 큐(Option 2-B) 재전송 시 과거 actualTakenAt 보존, MISSED -> TAKEN/SKIPPED 복구 전이 및 동일 상태 중복 재전송 400·수량 불변을 검증한다")
	void offlineIntakeQueueReplayPreservesTimestampRecoversFromMissedAndPreventsDuplicateDeduction() throws Exception {
		String ownerToken = signupAndGetAccessToken("p07_offline_owner@phillog.com", "김오프라인");
		String caregiverToken = signupAndGetAccessToken("p07_offline_caregiver@phillog.com", "박공동보호자");

		MvcResult profileResult = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "어머니",
								  "relationship": "PARENT",
								  "birthDate": "1955-04-12",
								  "gender": "FEMALE",
								  "morningSlotTime": "08:00",
								  "lunchSlotTime": "12:30",
								  "dinnerSlotTime": "18:30",
								  "missedThresholdMinutes": 60
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long profileId = readLong(profileResult, "$.data.profileId");

		inviteAndAccept(ownerToken, caregiverToken, profileId, "CAREGIVER_EDITOR");

		// 1회 2.0정, 초기 잔여 수량 10.0정 약물 등록
		MvcResult medResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "아모디핀정",
								  "groupName": "혈압약",
								  "dosageAmount": 2.0,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 10.0
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		Long medicationId = readLong(medResult, "$.data.medicationId");

		LocalDate today = LocalDate.now(SEOUL_ZONE);

		// 아침(08:00), 점심(12:30), 저녁(18:30) 3건 스케줄 일괄 등록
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
								      "mealTiming": "WITH_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    },
								    {
								      "medicationId": %d,
								      "scheduleType": "TIME_SLOT",
								      "timeSlot": "LUNCH",
								      "mealTiming": "WITH_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    },
								    {
								      "medicationId": %d,
								      "scheduleType": "TIME_SLOT",
								      "timeSlot": "DINNER",
								      "mealTiming": "WITH_MEAL",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(medicationId, today, medicationId, today, medicationId, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.createdCount").value(3));

		MvcResult initialChecklist = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs.length()").value(3))
				.andReturn();

		Long morningLogId = readLong(initialChecklist, "$.data.logs[0].logId");
		Long lunchLogId = readLong(initialChecklist, "$.data.logs[1].logId");
		Long dinnerLogId = readLong(initialChecklist, "$.data.logs[2].logId");

		// 오프라인 도중 유예 시간 경과로 아침(morningLogId)과 점심(lunchLogId)이 백엔드 스케줄러에 의해 MISSED로 자동 전환된 상황 시뮬레이션
		var morningEntity = intakeLogRepository.findById(morningLogId).orElseThrow();
		morningEntity.markMissed();
		var lunchEntity = intakeLogRepository.findById(lunchLogId).orElseThrow();
		lunchEntity.markMissed();
		intakeLogRepository.saveAllAndFlush(List.of(morningEntity, lunchEntity));

		// 1. 오프라인 중 MISSED 전환된 아침 로그에 대해 과거 복용 시각(actualTakenAt)을 담아 TAKEN 재전송
		// -> 200 OK (MISSED -> TAKEN), 과거 actualTakenAt 보존, 잔여 수량 10.0 -> 8.0 1회 차감
		String offlineMorningTakenAt = "2026-11-09T08:05:12+09:00";
		MvcResult morningReplayResult = mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "actualTakenAt": "%s",
								  "note": "오프라인 아침 복용 완료"
								}
								""".formatted(offlineMorningTakenAt)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("MISSED"))
				.andExpect(jsonPath("$.data.currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(8.0))
				.andExpect(jsonPath("$.data.lowStockWarning").value(false))
				.andReturn();
		assertThat(OffsetDateTime.parse(readString(morningReplayResult, "$.data.actualTakenAt")).toInstant())
				.isEqualTo(OffsetDateTime.parse(offlineMorningTakenAt).toInstant());

		// 2. 오프라인 중 MISSED 전환된 점심 로그에 대해 SKIPPED 재전송
		// -> 200 OK (MISSED -> SKIPPED), 잔여 수량 차감 없이 8.0 유지
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, lunchLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "SKIPPED",
								  "note": "오프라인 점심 외출로 건너뜀"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("MISSED"))
				.andExpect(jsonPath("$.data.currentStatus").value("SKIPPED"))
				.andExpect(jsonPath("$.data.actualTakenAt").doesNotExist())
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(8.0));

		// 3. 타 기기(공동 보호자) 또는 직전 타임아웃 요청으로 이미 동일 상태(TAKEN / SKIPPED / PENDING)가 서버에 반영된 경우
		// 오프라인 큐 중복 재전송 시 400 INTAKE_INVALID_STATUS_TRANSITION 반환 및 잔여 수량(8.0) 불변 검증
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, morningLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "actualTakenAt": "2026-11-09T09:00:00+09:00",
								  "note": "타 기기 중복 TAKEN 재전송"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, lunchLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "SKIPPED",
								  "note": "타 기기 중복 SKIPPED 재전송"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION.getCode()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, dinnerLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "PENDING"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION.getCode()));

		// 4. 저녁 로그(PENDING)에 대해서도 오프라인 탭 시각을 담아 TAKEN 재전송 -> 8.0 -> 6.0 차감(lowStockWarning=true: 6.0 <= 2.0 * 3) 및 과거 타임스탬프 보존
		String offlineDinnerTakenAt = "2026-11-09T18:35:45+09:00";
		MvcResult dinnerReplayResult = mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, dinnerLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "actualTakenAt": "%s",
								  "note": "보호자 오프라인 대리 복용 체크"
								}
								""".formatted(offlineDinnerTakenAt)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.previousStatus").value("PENDING"))
				.andExpect(jsonPath("$.data.currentStatus").value("TAKEN"))
				.andExpect(jsonPath("$.data.checkedByUserName").value("박공동보호자"))
				.andExpect(jsonPath("$.data.medicationRemainingQuantity").value(6.0))
				.andExpect(jsonPath("$.data.lowStockWarning").value(true))
				.andReturn();
		assertThat(OffsetDateTime.parse(readString(dinnerReplayResult, "$.data.actualTakenAt")).toInstant())
				.isEqualTo(OffsetDateTime.parse(offlineDinnerTakenAt).toInstant());

		// 5. 일간 체크리스트 재조회 시 최종 상태(TAKEN 2건, SKIPPED 1건, MISSED 0건)와 오프라인 복용 시각 보존 확인
		MvcResult finalChecklist = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.summary.totalCount").value(3))
				.andExpect(jsonPath("$.data.summary.takenCount").value(2))
				.andExpect(jsonPath("$.data.summary.skippedCount").value(1))
				.andExpect(jsonPath("$.data.summary.missedCount").value(0))
				.andExpect(jsonPath("$.data.logs[0].status").value("TAKEN"))
				.andExpect(jsonPath("$.data.logs[0].note").value("오프라인 아침 복용 완료"))
				.andExpect(jsonPath("$.data.logs[1].status").value("SKIPPED"))
				.andExpect(jsonPath("$.data.logs[1].note").value("오프라인 점심 외출로 건너뜀"))
				.andExpect(jsonPath("$.data.logs[2].status").value("TAKEN"))
				.andExpect(jsonPath("$.data.logs[2].checkedByUserName").value("박공동보호자"))
				.andReturn();
		assertThat(OffsetDateTime.parse(readString(finalChecklist, "$.data.logs[0].actualTakenAt")).toInstant())
				.isEqualTo(OffsetDateTime.parse(offlineMorningTakenAt).toInstant());
		assertThat(OffsetDateTime.parse(readString(finalChecklist, "$.data.logs[2].actualTakenAt")).toInstant())
				.isEqualTo(OffsetDateTime.parse(offlineDinnerTakenAt).toInstant());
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

	private String readString(MvcResult result, String jsonPathExpr) throws Exception {
		String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		return JsonPath.read(content, jsonPathExpr);
	}

	private Long readLong(MvcResult result, String jsonPathExpr) throws Exception {
		String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		Number number = JsonPath.read(content, jsonPathExpr);
		return number.longValue();
	}
}
