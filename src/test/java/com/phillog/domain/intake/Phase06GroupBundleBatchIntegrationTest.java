package com.phillog.domain.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.phillog.domain.drug.client.MfdsDurClient;
import com.phillog.domain.drug.client.MfdsEasyDrugClient;
import com.phillog.domain.drug.client.MfdsPermitClient;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.entity.DurContraindicatedTarget;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.drug.repository.DrugDurCacheRepository;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.WebPushSender;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TASK-P06-QA-01: Phase 06 약물 그룹화(groupName)·필터·고유 그룹 목록·응답 전파,
 * 동시간대 그룹 묶음 Web Push 3종(정시·다시 알림·보호자 미복용) 및 복수 스케줄 일괄 등록(/schedules/batch)
 * 원자성·RBAC·하위 호환 페이로드 E2E 통합 QA 검증 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase06GroupBundleBatchIntegrationTest {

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
	private PushSubscriptionRepository pushSubscriptionRepository;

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
	private WebPushSender webPushSender;

	private final Map<Long, String> inMemoryRefreshTokenStore = new ConcurrentHashMap<>();
	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
				.apply(springSecurity())
				.defaultResponseCharacterEncoding(StandardCharsets.UTF_8)
				.build();

		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		drugDurCacheRepository.deleteAllInBatch();
		drugCacheRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();

		inMemoryRefreshTokenStore.clear();
		reset(mfdsEasyDrugClient, mfdsPermitClient, mfdsDurClient, refreshTokenRepository, webPushSender);

		doAnswer(invocation -> {
			Long userId = invocation.getArgument(0);
			String token = invocation.getArgument(1);
			inMemoryRefreshTokenStore.put(userId, token);
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());

		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(inMemoryRefreshTokenStore.get(invocation.getArgument(0))));

		doAnswer(invocation -> {
			inMemoryRefreshTokenStore.remove(invocation.<Long>getArgument(0));
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));
	}

	@Test
	@DisplayName("약물 groupName CRUD·빈 문자열 해제·?groupName= 필터·필터 무관 DUR 교차 경고·/medications/groups·하위 응답 전파 E2E 검증")
	void medicationGroupCrudFilterDurCrossCheckAndPropagationE2E() throws Exception {
		SignupInfo owner = signupAndGetInfo("p06_grp_owner@phillog.com", "김그룹");
		SignupInfo viewer = signupAndGetInfo("p06_grp_viewer@phillog.com", "박열람");
		SignupInfo outsider = signupAndGetInfo("p06_grp_outsider@phillog.com", "최외부");

		Long profileId = createSubProfile(owner.accessToken(), "어머니", "PARENT");
		inviteAndAccept(owner.accessToken(), viewer.accessToken(), profileId, "VIEWER", false);

		// 병용금기 쌍(1001 <-> 1002) 캐시 시딩: 서로 다른 그룹에 등록해도 교차 경고 유지 확인용
		OffsetDateTime now = OffsetDateTime.now(SEOUL_ZONE);
		drugCacheRepository.saveAll(List.of(
				DrugCache.builder()
						.itemSeq("202600001")
						.itemName("코싹정")
						.entpName("한미약품")
						.etcOtcName("전문의약품")
						.dataSource(DrugDataSource.HYBRID)
						.lastSyncedAt(now)
						.permitSyncedAt(now)
						.build(),
				DrugCache.builder()
						.itemSeq("202600002")
						.itemName("노바스크정")
						.entpName("화이자")
						.etcOtcName("전문의약품")
						.dataSource(DrugDataSource.HYBRID)
						.lastSyncedAt(now)
						.permitSyncedAt(now)
						.build()
		));
		drugDurCacheRepository.saveAll(List.of(
				DrugDurCache.builder()
						.itemSeq("202600001")
						.contraindicatedItems(List.of(new DurContraindicatedTarget(
								"202600002", "노바스크정", "M102", "암로디핀", "혈압 변동 주의 병용금기", "병용금기"
						)))
						.lastSyncedAt(now)
						.build(),
				DrugDurCache.builder()
						.itemSeq("202600002")
						.contraindicatedItems(List.of(new DurContraindicatedTarget(
								"202600001", "코싹정", "M101", "세티리진", "혈압 변동 주의 병용금기", "병용금기"
						)))
						.lastSyncedAt(now)
						.build()
		));

		// 1. 51자 groupName Bean Validation 차단 (400 COMMON_INVALID_INPUT)
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "길이초과약물",
								  "groupName": "%s",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET"
								}
								""".formatted("가".repeat(51))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 2. 공백 트리밍 등록 + 미분류(공백) 등록
		Long medRhinitis1Id = createMedication(owner.accessToken(), profileId, "202600001", "코싹정", "  비염약  ", "식후 30분");
		Long medRhinitis2Id = createMedication(owner.accessToken(), profileId, null, "모메타손", "비염약", "취침 전");
		Long medBpId = createMedication(owner.accessToken(), profileId, "202600002", "노바스크정", "고혈압약", null);
		Long medUngroupedId = createMedication(owner.accessToken(), profileId, null, "비타민D", "   ", null);

		assertThat(medicationRepository.findById(medRhinitis1Id).orElseThrow().getGroupName()).isEqualTo("비염약");
		assertThat(medicationRepository.findById(medUngroupedId).orElseThrow().getGroupName()).isNull();

		// 3. 고유 그룹명 목록 조회(VIEWER 허용, outsider 403) - 오름차순 ["고혈압약", "비염약"]
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/groups", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", contains("고혈압약", "비염약")));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/groups", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsider.accessToken()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		// 4. ?groupName=비염약 필터: 비염약 2건만 반환하되 타 그룹(고혈압약) 노바스크와의 CONCOMITANT_CONTRAINDICATION 유지 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
						.param("groupName", "  비염약  "))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2))
				.andExpect(jsonPath("$.data[*].medicationId",
						containsInAnyOrder(medRhinitis1Id.intValue(), medRhinitis2Id.intValue())))
				.andExpect(jsonPath("$.data[?(@.medicationId == %d)].warnings[*].type".formatted(medRhinitis1Id),
						contains("CONCOMITANT_CONTRAINDICATION")));

		// 5. ?groupName= (빈 문자열) 필터: groupName == null 미분류 약물(비타민D)만 반환
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("groupName", ""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].medicationId").value(medUngroupedId))
				.andExpect(jsonPath("$.data[0].groupName").value(nullValue()));

		// 6. PATCH: groupName 생략 시 기존값 유지, "" 전달 시 null 해제, 다른 약물 비활성화 시 activeOnly 구분 확인
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, medRhinitis1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "코싹정10mg"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.displayName").value("코싹정10mg"))
				.andExpect(jsonPath("$.data.groupName").value("비염약"));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, medRhinitis2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "groupName": ""
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.groupName").value(nullValue()));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}", profileId, medBpId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "active": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.active").value(false));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/groups", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", contains("비염약")));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/groups", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("activeOnly", "false"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data", contains("고혈압약", "비염약")));

		// 7. 스케줄/체크리스트/순응도 통계 응답까지 groupName 전파 E2E 검증
		LocalDate today = LocalDate.now(SEOUL_ZONE);
		MvcResult batchRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    {
								      "medicationId": %d,
								      "scheduleType": "EXACT_TIME",
								      "customPlannedTime": "08:00",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    },
								    {
								      "medicationId": %d,
								      "scheduleType": "EXACT_TIME",
								      "customPlannedTime": "09:00",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(medRhinitis1Id, today, medUngroupedId, today)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.schedules[0].medicationGroupName").value("비염약"))
				.andExpect(jsonPath("$.data.schedules[1].medicationGroupName").value(nullValue()))
				.andReturn();

		mockMvc.perform(get("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[?(@.medicationId == %d)].medicationGroupName".formatted(medRhinitis1Id),
						contains("비염약")))
				.andExpect(jsonPath("$.data[?(@.medicationId == %d)].medicationGroupName".formatted(medUngroupedId),
						contains(nullValue())));

		MvcResult checklistRes = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs.length()").value(2))
				.andExpect(jsonPath("$.data.logs[?(@.medicationId == %d)].medicationGroupName".formatted(medRhinitis1Id),
						contains("비염약")))
				.andExpect(jsonPath("$.data.logs[?(@.medicationId == %d)].medicationGroupName".formatted(medUngroupedId),
						contains(nullValue())))
				.andReturn();

		String checklistJson = checklistRes.getResponse().getContentAsString(StandardCharsets.UTF_8);
		Long rhinitisLogId = findChecklistLogIdByMedicationId(checklistJson, medRhinitis1Id);

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profileId, rhinitisLogId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/adherence", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
						.param("startDate", today.toString())
						.param("endDate", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.byMedication[?(@.medicationId == %d)].groupName".formatted(medRhinitis1Id),
						contains("비염약")))
				.andExpect(jsonPath("$.data.byMedication[?(@.medicationId == %d)].groupName".formatted(medUngroupedId),
						contains(nullValue())));

		assertThat(batchRes).isNotNull();
	}

	@Test
	@DisplayName("일괄 스케줄 등록(/schedules/batch) 경계값(0/30/31건)·타 프로필 약물/설정오류 전체 롤백·당일 로그 선별 보정·RBAC E2E 검증")
	void scheduleBatchBoundariesRollbackCrossProfileAndDaySyncE2E() throws Exception {
		SignupInfo owner = signupAndGetInfo("p06_batch_owner@phillog.com", "이일괄");
		SignupInfo editor = signupAndGetInfo("p06_batch_editor@phillog.com", "김편집");
		SignupInfo viewer = signupAndGetInfo("p06_batch_viewer@phillog.com", "박열람");
		SignupInfo otherOwner = signupAndGetInfo("p06_batch_other@phillog.com", "정타인");

		Long profileId = owner.selfProfileId();
		inviteAndAccept(owner.accessToken(), editor.accessToken(), profileId, "CAREGIVER_EDITOR", true);
		inviteAndAccept(owner.accessToken(), viewer.accessToken(), profileId, "VIEWER", false);

		Long groupMedId = createMedication(owner.accessToken(), profileId, null, "아모디핀", "혈압약", null);
		Long otherProfileMedId = createMedication(otherOwner.accessToken(), otherOwner.selfProfileId(), null, "타인약물", "기타", null);
		LocalDate today = LocalDate.now(SEOUL_ZONE);

		// 1. VIEWER 403, 빈 배열 400, 31건 400 검증
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schedules\":[]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		String singleValidItem = """
				{
				  "medicationId": %d,
				  "scheduleType": "EXACT_TIME",
				  "customPlannedTime": "08:00",
				  "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
				  "startDate": "%s",
				  "alarmEnabled": true
				}
				""".formatted(groupMedId, today);

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schedules\":[" + singleValidItem + "]}"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		String items31 = IntStream.range(0, 31)
				.mapToObj(i -> """
						{
						  "medicationId": %d,
						  "scheduleType": "EXACT_TIME",
						  "customPlannedTime": "%02d:%02d",
						  "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
						  "startDate": "%s",
						  "alarmEnabled": true
						}
						""".formatted(groupMedId, i / 60 + 6, i % 60, today))
				.reduce((a, b) -> a + "," + b)
				.orElseThrow();

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schedules\":[" + items31 + "]}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 2. 원자적 롤백 #1: 1건 정상 + 2건 타 프로필 약물 ID 포함 -> 404 MEDICATION_NOT_FOUND & 부분 저장 0건
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    %s,
								    {
								      "medicationId": %d,
								      "scheduleType": "EXACT_TIME",
								      "customPlannedTime": "20:00",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(singleValidItem, otherProfileMedId, today)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEDICATION_NOT_FOUND"));

		assertThat(intakeScheduleRepository.findAllWithMedicationByProfileId(profileId)).isEmpty();
		assertThat(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(profileId, today)).isEmpty();

		// 3. 원자적 롤백 #2: 1건 정상 + 2건 endDate < startDate -> 400 SCHEDULE_INVALID_CONFIG & 부분 저장 0건
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    %s,
								    {
								      "medicationId": %d,
								      "scheduleType": "EXACT_TIME",
								      "customPlannedTime": "20:00",
								      "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
								      "startDate": "%s",
								      "endDate": "%s",
								      "alarmEnabled": true
								    }
								  ]
								}
								""".formatted(singleValidItem, groupMedId, today, today.minusDays(1))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("SCHEDULE_INVALID_CONFIG"));

		assertThat(intakeScheduleRepository.findAllWithMedicationByProfileId(profileId)).isEmpty();
		assertThat(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(profileId, today)).isEmpty();

		// 4. CAREGIVER_EDITOR 권한으로 최대 30건 일괄 등록 (당일 29건 + 내일 시작 1건 -> 스케줄 30건, 당일 IntakeLog 29건만 생성)
		LocalDate tomorrow = today.plusDays(1);
		String items30 = IntStream.range(0, 30)
				.mapToObj(i -> """
						{
						  "medicationId": %d,
						  "scheduleType": "EXACT_TIME",
						  "customPlannedTime": "%02d:%02d",
						  "daysOfWeek": ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"],
						  "startDate": "%s",
						  "alarmEnabled": true
						}
						""".formatted(groupMedId, 6 + (i / 60), i % 60, i == 29 ? tomorrow : today))
				.reduce((a, b) -> a + "," + b)
				.orElseThrow();

		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"schedules\":[" + items30 + "]}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.message").value("복약 스케줄 30건이 일괄 등록되었습니다."))
				.andExpect(jsonPath("$.data.createdCount").value(30))
				.andExpect(jsonPath("$.data.schedules.length()").value(30))
				.andExpect(jsonPath("$.data.schedules[0].medicationGroupName").value("혈압약"))
				.andExpect(jsonPath("$.data.schedules[29].medicationGroupName").value("혈압약"));

		assertThat(intakeScheduleRepository.findAllWithMedicationByProfileId(profileId)).hasSize(30);
		assertThat(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(profileId, today)).hasSize(29);
	}

	@Test
	@DisplayName("3종 Web Push 그룹/동시간대 묶음·미분류 개별 발송·instructionsMemo 비노출·플래그 일괄 갱신·JSON 직렬화 호환 E2E 검증")
	void bundledWebPushThreeTypesGroupFormattingAndFlagsE2E() throws Exception {
		SignupInfo owner = signupAndGetInfo("p06_push_owner@phillog.com", "이소유");
		SignupInfo caregiverOn = signupAndGetInfo("p06_push_cg_on@phillog.com", "박보호수신");
		SignupInfo caregiverOff = signupAndGetInfo("p06_push_cg_off@phillog.com", "최보호거부");

		Long motherProfileId = createSubProfile(owner.accessToken(), "어머니", "PARENT");
		mockMvc.perform(patch("/api/v1/profiles/{profileId}", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"missedThresholdMinutes\": 30}"))
				.andExpect(status().isOk());

		inviteAndAccept(owner.accessToken(), caregiverOn.accessToken(), motherProfileId, "CAREGIVER_EDITOR", true);
		inviteAndAccept(owner.accessToken(), caregiverOff.accessToken(), motherProfileId, "VIEWER", false);

		registerPushSubscription(owner.accessToken(), "https://push.example.com/p06-owner");
		registerPushSubscription(caregiverOn.accessToken(), "https://push.example.com/p06-cg-on");
		registerPushSubscription(caregiverOff.accessToken(), "https://push.example.com/p06-cg-off");

		// 약물 4종: 비염약(민감 메모 포함) 2건, 혈압약 1건, 미분류 2건
		Long rhinitis1Id = createMedication(owner.accessToken(), motherProfileId, null, "코싹정", "비염약", "민감복약지도_비공개");
		Long rhinitis2Id = createMedication(owner.accessToken(), motherProfileId, null, "모메타손", "비염약", "민감복약지도2");
		Long bpId = createMedication(owner.accessToken(), motherProfileId, null, "노바스크", "혈압약", "고혈압메모");
		Long ungrouped1Id = createMedication(owner.accessToken(), motherProfileId, null, "비타민D", null, null);
		Long ungrouped2Id = createMedication(owner.accessToken(), motherProfileId, null, "유산균", null, null);

		LocalDate today = LocalDate.now(SEOUL_ZONE);
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules/batch", motherProfileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "schedules": [
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:00", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true},
								    {"medicationId": %d, "scheduleType": "EXACT_TIME", "customPlannedTime": "08:20", "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"], "startDate": "%s", "alarmEnabled": true}
								  ]
								}
								""".formatted(
								rhinitis1Id, today,
								rhinitis2Id, today,
								bpId, today,
								ungrouped1Id, today,
								ungrouped2Id, today,
								rhinitis1Id, today
						)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.createdCount").value(6));

		List<IntakeLog> logs = intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(motherProfileId, today);
		assertThat(logs).hasSize(6);
		// ORDER BY scheduledDateTime ASC, id ASC -> [0..4]=08:00 (비염약2, 혈압약1, 미분류2), [5]=08:20 (비염약1)
		Long rhinitis0800RepId = logs.get(0).getId();
		Long rhinitis0800SecondId = logs.get(1).getId();
		Long bp0800Id = logs.get(2).getId();
		Long ungrouped1LogId = logs.get(3).getId();
		Long ungrouped2LogId = logs.get(4).getId();
		Long rhinitis0820LogId = logs.get(5).getId();

		// 1. 정시 알림(08:05 KST): 비염약(08:00 2건 묶음 1) + 혈압약(단건 1) + 미분류(개별 2) = 4건 발송 (08:20 제외)
		OffsetDateTime onTimeNow = ZonedDateTime.of(today, LocalTime.of(8, 5), SEOUL_ZONE).toOffsetDateTime();
		int onTimeSent = intakeNotificationBatchService.processDueReminders(onTimeNow);
		assertThat(onTimeSent).isEqualTo(4);

		ArgumentCaptor<WebPushPayload> onTimeCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(4)).send(any(PushSubscription.class), onTimeCaptor.capture());

		List<WebPushPayload> onTimePayloads = onTimeCaptor.getAllValues();
		assertThat(onTimePayloads)
				.extracting(WebPushPayload::body)
				.containsExactlyInAnyOrder(
						"어머니님의 [비염약 · 코싹정 외 1건] 복용 시간입니다.",
						"어머니님의 [혈압약 · 노바스크] 복용 시간입니다.",
						"어머니님의 [비타민D] 복용 시간입니다.",
						"어머니님의 [유산균] 복용 시간입니다."
				)
				.allSatisfy(body -> assertThat(body).doesNotContain("민감복약지도"));

		WebPushPayload rhinitisOnTime = findPayloadContaining(onTimePayloads, "[비염약 · 코싹정 외 1건]");
		assertThat(rhinitisOnTime.tag()).isEqualTo("intake-reminder-group-" + rhinitis0800RepId);
		assertThat(rhinitisOnTime.data())
				.containsEntry("type", "INTAKE_REMINDER")
				.containsEntry("profileId", motherProfileId)
				.containsEntry("intakeLogId", rhinitis0800RepId)
				.containsEntry("intakeLogIds", List.of(rhinitis0800RepId, rhinitis0800SecondId))
				.containsEntry("count", 2)
				.containsEntry("groupName", "비염약");

		// Jackson 3 JSON 직렬화 및 미분류 groupName=null 포함 여부 검증
		WebPushPayload ungroupedOnTime = findPayloadContaining(onTimePayloads, "[비타민D]");
		JsonNode ungroupedJson = jsonMapper.readTree(jsonMapper.writeValueAsString(ungroupedOnTime));
		assertThat(ungroupedJson.path("tag").asString()).isEqualTo("intake-reminder-" + ungrouped1LogId);
		assertThat(ungroupedJson.path("data").path("intakeLogId").asLong()).isEqualTo(ungrouped1LogId);
		assertThat(ungroupedJson.path("data").path("count").asInt()).isEqualTo(1);
		assertThat(ungroupedJson.path("data").has("groupName")).isTrue();
		assertThat(ungroupedJson.path("data").get("groupName").isNull()).isTrue();

		// 08:00 로그 5건 모두 reminderSent = true, 08:20 로그 reminderSent = false 확인
		assertThat(intakeLogRepository.findById(rhinitis0800RepId).orElseThrow().isReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(rhinitis0800SecondId).orElseThrow().isReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(bp0800Id).orElseThrow().isReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(ungrouped1LogId).orElseThrow().isReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(ungrouped2LogId).orElseThrow().isReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(rhinitis0820LogId).orElseThrow().isReminderSent()).isFalse();

		// 2. 다시 알림(Snooze): 08:00 비염약 1건(snooze 1회) + 08:20 비염약 1건(snooze 2회) + 미분류 2건(각각 snooze 1회)
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		snoozeViaApi(owner.accessToken(), motherProfileId, rhinitis0800RepId, 10);
		snoozeViaApi(owner.accessToken(), motherProfileId, rhinitis0820LogId, 10);
		snoozeViaApi(owner.accessToken(), motherProfileId, rhinitis0820LogId, 10);
		snoozeViaApi(owner.accessToken(), motherProfileId, ungrouped1LogId, 10);
		snoozeViaApi(owner.accessToken(), motherProfileId, ungrouped2LogId, 10);

		OffsetDateTime maxSnoozeAt = List.of(rhinitis0800RepId, rhinitis0820LogId, ungrouped1LogId, ungrouped2LogId).stream()
				.map(id -> intakeLogRepository.findById(id).orElseThrow().getNextSnoozeAt())
				.max(OffsetDateTime::compareTo)
				.orElseThrow();

		// INTAKE_SNOOZE_REMINDER는 (profileId, groupName) 기준 묶음 -> 08:00 + 08:20 비염약 2건이 1건(max snoozeCount=2)으로 묶임 + 미분류 2건 = 3건
		int snoozeSent = intakeNotificationBatchService.processDueReminders(maxSnoozeAt.plusSeconds(1));
		assertThat(snoozeSent).isEqualTo(3);

		ArgumentCaptor<WebPushPayload> snoozeCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(3)).send(any(PushSubscription.class), snoozeCaptor.capture());

		List<WebPushPayload> snoozePayloads = snoozeCaptor.getAllValues();
		assertThat(snoozePayloads)
				.extracting(WebPushPayload::body)
				.containsExactlyInAnyOrder(
						"어머니님의 [비염약 · 코싹정 외 1건] 복용 확인을 잊지 마세요.",
						"어머니님의 [비타민D] 복용 확인을 잊지 마세요.",
						"어머니님의 [유산균] 복용 확인을 잊지 마세요."
				);

		WebPushPayload rhinitisSnooze = findPayloadContaining(snoozePayloads, "[비염약 · 코싹정 외 1건]");
		assertThat(rhinitisSnooze.tag()).isEqualTo("intake-snooze-group-" + rhinitis0800RepId + "-2");
		assertThat(rhinitisSnooze.data())
				.containsEntry("type", "INTAKE_SNOOZE_REMINDER")
				.containsEntry("intakeLogId", rhinitis0800RepId)
				.containsEntry("intakeLogIds", List.of(rhinitis0800RepId, rhinitis0820LogId))
				.containsEntry("count", 2)
				.containsEntry("groupName", "비염약")
				.containsEntry("snoozeCount", 2);

		assertThat(intakeLogRepository.findById(rhinitis0800RepId).orElseThrow().isSnoozeReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(rhinitis0820LogId).orElseThrow().isSnoozeReminderSent()).isTrue();

		// 3. 보호자 미복용 알림(08:55 KST, 08:00 + 30m AND 08:20 + 30m 모두 경과):
		// 비염약(08:00 2건 묶음) vs 비염약(08:20 1건 분리), 혈압약(단건), 미분류(개별 2건) = 총 5건, receiveMissedAlert=true 보호자 1명에게만 발송
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		OffsetDateTime missedNow = ZonedDateTime.of(today, LocalTime.of(8, 55), SEOUL_ZONE).toOffsetDateTime();
		int missedCount = intakeNotificationBatchService.processMissedIntakeLogs(missedNow);
		assertThat(missedCount).isEqualTo(6);

		ArgumentCaptor<PushSubscription> cgSubCaptor = ArgumentCaptor.forClass(PushSubscription.class);
		ArgumentCaptor<WebPushPayload> missedCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(5)).send(cgSubCaptor.capture(), missedCaptor.capture());

		assertThat(cgSubCaptor.getAllValues())
				.extracting(PushSubscription::getEndpoint)
				.containsOnly("https://push.example.com/p06-cg-on");

		List<WebPushPayload> missedPayloads = missedCaptor.getAllValues();
		assertThat(missedPayloads)
				.extracting(WebPushPayload::body)
				.containsExactlyInAnyOrder(
						"어머니님이 [비염약 · 코싹정 외 1건] 복용을 아직 완료하지 않았습니다.",
						"어머니님이 [비염약 · 코싹정] 복용을 아직 완료하지 않았습니다.",
						"어머니님이 [혈압약 · 노바스크] 복용을 아직 완료하지 않았습니다.",
						"어머니님이 [비타민D] 복용을 아직 완료하지 않았습니다.",
						"어머니님이 [유산균] 복용을 아직 완료하지 않았습니다."
				)
				.allSatisfy(body -> assertThat(body).doesNotContain("민감복약지도"));

		// 묶음 내 전 로그 MISSED 상태 일괄 전환 확인
		List<IntakeLog> afterMissedLogs = intakeLogRepository
				.findAllWithDetailsByProfileIdAndScheduledDate(motherProfileId, today);
		assertThat(afterMissedLogs).hasSize(6)
				.allSatisfy(item -> assertThat(item.getStatus()).isEqualTo(IntakeStatus.MISSED));
	}

	private Long findChecklistLogIdByMedicationId(String checklistJson, Long medicationId) {
		JsonNode logsNode = jsonMapper.readTree(checklistJson).path("data").path("logs");
		for (JsonNode item : logsNode) {
			if (item.path("medicationId").asLong() == medicationId) {
				return item.path("logId").asLong();
			}
		}
		throw new AssertionError("체크리스트에서 약물 ID를 찾을 수 없습니다: " + medicationId);
	}

	private WebPushPayload findPayloadContaining(List<WebPushPayload> payloads, String fragment) {
		return payloads.stream()
				.filter(payload -> payload.body() != null && payload.body().contains(fragment))
				.findFirst()
				.orElseThrow(() -> new AssertionError("페이로드를 찾을 수 없습니다: " + fragment));
	}

	private SignupInfo signupAndGetInfo(String email, String name) throws Exception {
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
		return new SignupInfo(
				readLong(result, "$.data.userId"),
				readLong(result, "$.data.defaultProfileId"),
				readString(result, "$.data.accessToken")
		);
	}

	private Long createSubProfile(String accessToken, String name, String relationship) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/profiles")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "name": "%s",
								  "relationship": "%s"
								}
								""".formatted(name, relationship)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.profileId");
	}

	private void inviteAndAccept(
			String ownerToken,
			String caregiverToken,
			Long profileId,
			String shareRole,
			boolean receiveMissedAlert
	) throws Exception {
		MvcResult inviteResult = mockMvc.perform(post("/api/v1/profiles/{profileId}/shares/invite", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "shareRole": "%s",
								  "receiveMissedAlert": %s,
								  "validHours": 24
								}
								""".formatted(shareRole, receiveMissedAlert)))
				.andExpect(status().isCreated())
				.andReturn();

		String inviteCode = readString(inviteResult, "$.data.inviteCode");

		mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"inviteCode\": \"%s\"}".formatted(inviteCode)))
				.andExpect(status().isOk());
	}

	private void registerPushSubscription(String accessToken, String endpoint) throws Exception {
		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "%s",
								  "p256dh": "p256dh-test",
								  "auth": "auth-test",
								  "userAgent": "JUnit-Chrome"
								}
								""".formatted(endpoint)))
				.andExpect(status().isCreated());
	}

	private Long createMedication(
			String accessToken,
			Long profileId,
			String itemSeq,
			String displayName,
			String groupName,
			String instructionsMemo
	) throws Exception {
		String itemSeqJson = itemSeq != null ? "\"" + itemSeq + "\"" : "null";
		String groupJson = groupName != null ? "\"" + groupName + "\"" : "null";
		String memoJson = instructionsMemo != null ? "\"" + instructionsMemo + "\"" : "null";

		MvcResult result = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "itemSeq": %s,
								  "displayName": "%s",
								  "groupName": %s,
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 30.0,
								  "instructionsMemo": %s
								}
								""".formatted(itemSeqJson, displayName, groupJson, memoJson)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.medicationId");
	}

	private void snoozeViaApi(String accessToken, Long profileId, Long logId, int minutes) throws Exception {
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze", profileId, logId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"snoozeMinutes\": %d}".formatted(minutes)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SNOOZED"));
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

	private record SignupInfo(Long userId, Long selfProfileId, String accessToken) {
	}
}
