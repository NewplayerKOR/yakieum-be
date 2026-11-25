package com.yakieum.domain.phase13;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.client.PrescriptionOcrClient;
import com.yakieum.domain.medication.dto.OcrExtractedMedication;
import com.yakieum.domain.medication.dto.OcrExtractionResult;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRefillLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.WebPushNotificationService;
import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.symptom.repository.SymptomLogRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.TokenRevocationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Phase 13 OCR 특수문자 정규화·3단계 폴백 매칭, 외용제 투여경로·단위 확장 및 Web Push 문구 맥락화 통합 E2E 테스트.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase13OcrRouteIntegrationTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

	@Autowired
	private JsonMapper jsonMapper;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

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
	private DrugService drugService;

	@MockitoBean
	private PrescriptionOcrClient prescriptionOcrClient;

	@MockitoBean
	private WebPushNotificationService webPushNotificationService;

	private User ownerUser;
	private User editorUser;
	private Profile ownerProfile;
	private String ownerToken;
	private String editorToken;
	private final List<WebPushPayload> capturedPushPayloads = new ArrayList<>();

	@BeforeEach
	void setUp() {
		capturedPushPayloads.clear();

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

		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(Long.class), any(Long.class)))
				.thenReturn(false);

		lenient().doAnswer(inv -> {
			capturedPushPayloads.add(inv.getArgument(1));
			return null;
		}).when(webPushNotificationService).sendToUsersAsync(any(), any(WebPushPayload.class));

		lenient().doAnswer(inv -> {
			capturedPushPayloads.add(inv.getArgument(1));
			return null;
		}).when(webPushNotificationService).sendToUsersAsync(any(), any(WebPushPayload.class), any());

		ownerUser = userRepository.save(User.builder()
				.email("p13-owner@example.com")
				.passwordHash("hashed")
				.name("김약이음")
				.authProvider(AuthProvider.LOCAL)
				.build());
		editorUser = userRepository.save(User.builder()
				.email("p13-editor@example.com")
				.passwordHash("hashed")
				.name("박보호자")
				.authProvider(AuthProvider.LOCAL)
				.build());

		ownerProfile = profileRepository.save(Profile.builder()
				.ownerUser(ownerUser)
				.name("김약이음")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.of(1992, 4, 15))
				.gender(Gender.FEMALE)
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(editorUser)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.inviteCode("P13EDIT01")
				.inviteExpiresAt(OffsetDateTime.now(KST).plusDays(1))
				.build());

		ownerToken = jwtTokenProvider.createAccessToken(ownerUser.getId(), ownerUser.getEmail());
		editorToken = jwtTokenProvider.createAccessToken(editorUser.getId(), editorUser.getEmail());
	}

	@Test
	@DisplayName("TASK-P13-DEV-01: 특수문자·함량 포함 OCR 약물명 3단계 폴백 매칭 및 DUR 자동 점검 E2E 검증")
	void ocrSpecialCharFallbackAndDurCheckEndToEnd() throws Exception {
		DrugCache tylenolCache = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람(아세트아미노펜)")
				.entpName("한국존슨앤드존슨판매(유)")
				.etcOtcName("일반의약품")
				.mainIngredient("아세트아미노펜")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now(KST))
				.build());

		when(prescriptionOcrClient.extract(any(), any(), any())).thenReturn(new OcrExtractionResult(
				"GEMINI",
				List.of(new OcrExtractedMedication(
						"타이레놀정_500mg",
						new BigDecimal("1.00"),
						DosageUnit.TABLET,
						3,
						3,
						List.of(TimeSlot.MORNING, TimeSlot.LUNCH, TimeSlot.DINNER),
						0.96
				))
		));

		PageResponse<DrugSearchItemResponse> emptyPage = new PageResponse<>(List.of(), 0, 1, 0, 0, false);
		when(drugService.searchDrugs(eq("타이레놀정 500mg"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(emptyPage);
		when(drugService.searchDrugs(eq("타이레놀정"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(DrugSearchItemResponse.from(tylenolCache)), 0, 1, 1, 1, false));
		when(drugService.getOrSyncLightweightDrugsByItemSeqs(any()))
				.thenReturn(Map.of("202106092", tylenolCache));
		when(drugService.findDurCacheMapByItemSeqs(any())).thenReturn(Map.of());

		MockMultipartFile jpeg = new MockMultipartFile("file", "rx.jpg", "image/jpeg", new byte[]{1, 2, 3});
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(jpeg)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.items[0].rawMedicationName").value("타이레놀정_500mg"))
				.andExpect(jsonPath("$.data.items[0].matchedDrug.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.durCheck.checkedCount").value(1));
	}

	@Test
	@DisplayName("TASK-P13-DEV-02: 외용제 투여경로·단위(APPLY/GRAM) CRUD, 하위 호환 ORAL 기본값 및 5종 DTO 전파 검증")
	void topicalMedicationRouteCrudAndDtoPropagation() throws Exception {
		// 1. 투여경로 미전달 등록 -> 하위 호환 기본값 ORAL
		String oralCreateBody = """
				{
				  "displayName": "비타민C",
				  "dosageAmount": 1.00,
				  "dosageUnit": "TABLET"
				}
				""";
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(oralCreateBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.administrationRoute").value("ORAL"));

		// 2. 외용제(TOPICAL + APPLY) PRN 등록
		String topicalCreateBody = """
				{
				  "displayName": "후시딘연고",
				  "groupName": "피부연고",
				  "dosageAmount": 1.00,
				  "dosageUnit": "APPLY",
				  "administrationRoute": "TOPICAL",
				  "prn": true,
				  "minIntervalHours": 4,
				  "maxDailyDoses": 3
				}
				""";
		String createdJson = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(topicalCreateBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.dosageUnit").value("APPLY"))
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"))
				.andReturn().getResponse().getContentAsString();
		long topicalMedId = jsonMapper.readTree(createdJson).path("data").path("medicationId").asLong();

		// 3. PATCH 시 administrationRoute 생략 -> 기존 TOPICAL 유지 + dosageUnit GRAM 변경
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}",
						ownerProfile.getId(), topicalMedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"dosageUnit\":\"GRAM\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.dosageUnit").value("GRAM"))
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"));

		// 4. 스케줄 등록 -> IntakeScheduleResponse.administrationRoute 전파
		String scheduleBody = String.format("""
				{
				  "medicationId": %d,
				  "scheduleType": "TIME_SLOT",
				  "timeSlot": "MORNING",
				  "mealTiming": "ANYTIME",
				  "plannedTime": "08:30",
				  "daysOfWeek": ["MON","TUE","WED","THU","FRI","SAT","SUN"],
				  "startDate": "%s",
				  "alarmEnabled": true
				}
				""", topicalMedId, LocalDate.now(KST));
		mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(scheduleBody))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"));

		// 5. 일간 체크리스트 -> IntakeLogItemResponse.administrationRoute 전파
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", LocalDate.now(KST).toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs[0].administrationRoute").value("TOPICAL"));

		// 6. PRN 기록 -> PrnIntakeLogResponse.administrationRoute 전파 + 대리 기록 Web Push "사용" 문구 검증
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"medicationId\":" + topicalMedId + ",\"dosageAmount\":1.00}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"));

		assertThat(capturedPushPayloads)
				.anySatisfy(payload -> assertThat(payload.body()).contains("필요시 사용(PRN)"));

		// 7. 진료 요약 리포트 -> MedicalSummaryReportResponse.ActiveMedicationItem.administrationRoute 전파
		String reportJson = mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary",
						ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("days", "30"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode activeMeds = jsonMapper.readTree(reportJson).path("data").path("activeMedications");
		boolean foundTopical = false;
		for (JsonNode node : activeMeds) {
			if (node.path("medicationId").asLong() == topicalMedId) {
				assertThat(node.path("administrationRoute").asString()).isEqualTo("TOPICAL");
				foundTopical = true;
			}
		}
		assertThat(foundTopical).isTrue();
	}

	@Test
	@DisplayName("TASK-P13-DEV-02: 비경구 단독·전원 비경구 그룹 Web Push '사용' 분기 및 경구·혼재 그룹 '복용' 유지 검증")
	void webPushWordingContextualizesNonOralVsMixedGroups() {
		OffsetDateTime now = OffsetDateTime.now(KST).withSecond(0).withNano(0);
		LocalDate today = now.toLocalDate();

		// 1. 전원 비경구 그룹 (TOPICAL + OPHTHALMIC) -> "사용"
		Medication ointment = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("마데카솔연고")
				.groupName("외용묶음")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.APPLY)
				.administrationRoute(AdministrationRoute.TOPICAL)
				.build());
		Medication eyeDrop = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("인공눈물")
				.groupName("외용묶음")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.DROP)
				.administrationRoute(AdministrationRoute.OPHTHALMIC)
				.build());

		// 2. 경구 + 비경구 혼재 그룹 (ORAL + TOPICAL) -> "복용" 유지
		Medication oralMed = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("알레르기정")
				.groupName("혼재묶음")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.administrationRoute(AdministrationRoute.ORAL)
				.build());
		Medication mixedCream = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("보습크림")
				.groupName("혼재묶음")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.GRAM)
				.administrationRoute(AdministrationRoute.TOPICAL)
				.build());

		savePendingLog(ointment, today, now);
		savePendingLog(eyeDrop, today, now);
		savePendingLog(oralMed, today, now);
		savePendingLog(mixedCream, today, now);

		int sent = intakeNotificationBatchService.processDueReminders(now);
		assertThat(sent).isEqualTo(2);
		assertThat(capturedPushPayloads)
				.anySatisfy(payload -> {
					assertThat(payload.body()).contains("외용묶음");
					assertThat(payload.body()).contains("사용 시간입니다.");
				})
				.anySatisfy(payload -> {
					assertThat(payload.body()).contains("혼재묶음");
					assertThat(payload.body()).contains("복용 시간입니다.");
				});
	}

	private void savePendingLog(Medication medication, LocalDate today, OffsetDateTime scheduledDateTime) {
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(ownerProfile)
				.medication(medication)
				.scheduleType(ScheduleType.EXACT_TIME)
				.mealTiming(MealTiming.ANYTIME)
				.plannedTime(LocalTime.of(9, 0))
				.daysOfWeekMask("1111111")
				.startDate(today.minusDays(1))
				.alarmEnabled(true)
				.active(true)
				.build());
		intakeLogRepository.save(IntakeLog.builder()
				.profile(ownerProfile)
				.medication(medication)
				.schedule(schedule)
				.scheduledDate(today)
				.scheduledDateTime(scheduledDateTime)
				.status(IntakeStatus.PENDING)
				.build());
	}
}
