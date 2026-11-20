package com.phillog.domain.phase13;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.entity.DurContraindicatedTarget;
import com.phillog.domain.drug.repository.DrugCacheRepository;
import com.phillog.domain.drug.repository.DrugDurCacheRepository;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.intake.repository.PrnIntakeLogRepository;
import com.phillog.domain.medication.client.PrescriptionOcrClient;
import com.phillog.domain.medication.dto.OcrExtractedMedication;
import com.phillog.domain.medication.dto.OcrExtractionResult;
import com.phillog.domain.medication.entity.AdministrationRoute;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRefillLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.WebPushNotificationService;
import com.phillog.domain.profile.entity.Gender;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.entity.ShareRole;
import com.phillog.domain.profile.entity.ShareStatus;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.symptom.repository.SymptomLogRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.security.JwtTokenProvider;
import com.phillog.global.security.TokenRevocationService;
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
 * TASK-P13-QA-01 독립 QA 통합 E2E 검증 테스트.
 *
 * <p>Phase 13(OCR 약물명 특수문자 정규화·3단계 폴백 매칭·DUR 위험 충돌 연동, 외용제 투여경로 6종·
 * 도포 단위 APPLY/GRAM CRUD·하위 호환 ORAL 기본값·5종 DTO 전파·잘못된 Enum 400, 비경구/경구/혼재
 * 정시·Snooze·미복용·대리 완료 Web Push 문구 분기)를 교차 검증한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase13QaEndToEndVerificationTest {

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
				.email("p13-qa-owner@example.com")
				.passwordHash("hashed")
				.name("QA오너")
				.authProvider(AuthProvider.LOCAL)
				.build());
		editorUser = userRepository.save(User.builder()
				.email("p13-qa-editor@example.com")
				.passwordHash("hashed")
				.name("QA보호자")
				.authProvider(AuthProvider.LOCAL)
				.build());

		ownerProfile = profileRepository.save(Profile.builder()
				.ownerUser(ownerUser)
				.name("QA대상자")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.of(1985, 9, 20))
				.gender(Gender.MALE)
				.missedThresholdMinutes(60)
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(editorUser)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.inviteCode("P13QAED01")
				.inviteExpiresAt(OffsetDateTime.now(KST).plusDays(1))
				.build());

		ownerToken = jwtTokenProvider.createAccessToken(ownerUser.getId(), ownerUser.getEmail());
		editorToken = jwtTokenProvider.createAccessToken(editorUser.getId(), editorUser.getEmail());
	}

	@Test
	@DisplayName("QA-E2E-1: OCR 특수문자 정규화 2차/3차 폴백 매칭, 특수문자 전용 스킵, 원본 보존 및 기존 약물 DUR DANGER 충돌 연동")
	void qaOcrThreeStageFallbackNormalizationAndDurDangerConflict() throws Exception {
		DrugCache activeDrug = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("201900888")
				.itemName("기존활성약물정")
				.entpName("테스트제약")
				.etcOtcName("전문의약품")
				.mainIngredient("성분X")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now(KST))
				.build());
		medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.drugCache(activeDrug)
				.displayName("기존활성약물정")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.administrationRoute(AdministrationRoute.ORAL)
				.active(true)
				.build());

		DrugCache stage2Drug = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("202106092")
				.itemName("타이레놀정500밀리그람")
				.entpName("한국존슨앤드존슨판매(유)")
				.etcOtcName("일반의약품")
				.mainIngredient("아세트아미노펜")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now(KST))
				.build());
		DrugCache stage3Drug = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("202000333")
				.itemName("아목시실린캡슐250밀리그램")
				.entpName("대한제약")
				.etcOtcName("전문의약품")
				.mainIngredient("아목시실린")
				.dataSource(DrugDataSource.PERMIT_INFO)
				.lastSyncedAt(OffsetDateTime.now(KST))
				.build());

		DrugDurCache stage3Dur = drugDurCacheRepository.save(DrugDurCache.builder()
				.itemSeq("202000333")
				.contraindicatedItems(List.of(new DurContraindicatedTarget(
						"201900888",
						"기존활성약물정",
						"INGR-888",
						"성분X",
						"병용 시 심각한 상호작용 위험",
						null
				)))
				.lastSyncedAt(OffsetDateTime.now(KST))
				.build());

		when(prescriptionOcrClient.extract(any(), any(), any())).thenReturn(new OcrExtractionResult(
				"OPENAI",
				List.of(
						new OcrExtractedMedication(
								"타이레놀정-500mg(아세트아미노펜)",
								new BigDecimal("1.00"),
								DosageUnit.TABLET,
								3,
								3,
								List.of(TimeSlot.MORNING, TimeSlot.LUNCH, TimeSlot.DINNER),
								0.95
						),
						new OcrExtractedMedication(
								"아목시실린/클라불란산_250mg",
								new BigDecimal("1.00"),
								DosageUnit.CAPSULE,
								2,
								5,
								List.of(TimeSlot.MORNING, TimeSlot.DINNER),
								0.91
						),
						new OcrExtractedMedication(
								"___---///",
								new BigDecimal("1.00"),
								DosageUnit.TABLET,
								1,
								1,
								List.of(TimeSlot.MORNING),
								0.40
						)
				)
		));

		PageResponse<DrugSearchItemResponse> emptyPage = new PageResponse<>(List.of(), 0, 1, 0, 0, false);
		when(drugService.searchDrugs(any(), eq("ALL"), eq(false), eq(0), eq(1))).thenReturn(emptyPage);
		// 2차 폴백 매칭: "타이레놀정"
		when(drugService.searchDrugs(eq("타이레놀정"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(DrugSearchItemResponse.from(stage2Drug)), 0, 1, 1, 1, false));
		// 3차 폴백 매칭(1차 "아목시실린 클라불란산 250mg", 2차 "아목시실린 클라불란산" 모두 미매칭 후 3차 첫 의미 토큰 "아목시실린")
		when(drugService.searchDrugs(eq("아목시실린"), eq("ALL"), eq(false), eq(0), eq(1)))
				.thenReturn(new PageResponse<>(List.of(DrugSearchItemResponse.from(stage3Drug)), 0, 1, 1, 1, false));
		when(drugService.getOrSyncLightweightDrugsByItemSeqs(any()))
				.thenReturn(Map.of("202106092", stage2Drug, "202000333", stage3Drug));
		when(drugService.findDurCacheMapByItemSeqs(any()))
				.thenReturn(Map.of("202000333", stage3Dur));

		MockMultipartFile png = new MockMultipartFile("file", "rx.png", "image/png", new byte[]{1, 2, 3, 4});
		mockMvc.perform(multipart("/api/v1/profiles/{profileId}/medications/ocr-draft", ownerProfile.getId())
						.file(png)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.provider").value("OPENAI"))
				.andExpect(jsonPath("$.data.items.length()").value(3))
				.andExpect(jsonPath("$.data.items[0].rawMedicationName").value("타이레놀정-500mg(아세트아미노펜)"))
				.andExpect(jsonPath("$.data.items[0].matchedDrug.itemSeq").value("202106092"))
				.andExpect(jsonPath("$.data.items[1].rawMedicationName").value("아목시실린/클라불란산_250mg"))
				.andExpect(jsonPath("$.data.items[1].matchedDrug.itemSeq").value("202000333"))
				.andExpect(jsonPath("$.data.items[2].rawMedicationName").value("___---///"))
				.andExpect(jsonPath("$.data.items[2].matchedDrug").doesNotExist())
				.andExpect(jsonPath("$.data.durCheck.checkedCount").value(2))
				.andExpect(jsonPath("$.data.durCheck.hasDangerWarning").value(true))
				.andExpect(jsonPath("$.data.durCheck.conflicts[0].type").value("CONCOMITANT_CONTRAINDICATION"));

		verify(drugService).searchDrugs("아목시실린 클라불란산 250mg", "ALL", false, 0, 1);
		verify(drugService).searchDrugs("아목시실린 클라불란산", "ALL", false, 0, 1);
		verify(drugService).searchDrugs("아목시실린", "ALL", false, 0, 1);
	}

	@Test
	@DisplayName("QA-E2E-2: 투여경로 6종·도포 단위(APPLY/GRAM) CRUD, 하위 호환 ORAL 기본값, 미지원 Enum 400 및 5종 응답 DTO 전파")
	void qaAdministrationRouteSixValuesUnitsBackwardCompatAndFiveDtoPropagation() throws Exception {
		// 1. 잘못된 administrationRoute / dosageUnit -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"displayName\":\"오류약\",\"dosageAmount\":1,\"dosageUnit\":\"TABLET\",\"administrationRoute\":\"SUBCUTANEOUS\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"displayName\":\"오류단위\",\"dosageAmount\":1,\"dosageUnit\":\"SPOON\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value(ErrorCode.COMMON_INVALID_INPUT.getCode()));

		// 2. administrationRoute 미전달 -> 기본값 ORAL
		String oralResp = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"displayName\":\"기본경구약\",\"dosageAmount\":1.00,\"dosageUnit\":\"TABLET\"}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.administrationRoute").value("ORAL"))
				.andReturn().getResponse().getContentAsString();
		long oralMedId = jsonMapper.readTree(oralResp).path("data").path("medicationId").asLong();

		// 3. TOPICAL + APPLY 등록 후 PATCH(생략 시 유지 -> OPHTHALMIC -> INHALATION -> PATCH -> OTHER 순차 변경)
		String topicalResp = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "에스로반연고",
								  "dosageAmount": 1.00,
								  "dosageUnit": "APPLY",
								  "administrationRoute": "TOPICAL",
								  "prn": true,
								  "minIntervalHours": 4,
								  "maxDailyDoses": 3
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"))
				.andExpect(jsonPath("$.data.dosageUnit").value("APPLY"))
				.andReturn().getResponse().getContentAsString();
		long topicalMedId = jsonMapper.readTree(topicalResp).path("data").path("medicationId").asLong();

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}",
						ownerProfile.getId(), topicalMedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"dosageUnit\":\"GRAM\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"))
				.andExpect(jsonPath("$.data.dosageUnit").value("GRAM"));

		for (String route : List.of("OPHTHALMIC", "INHALATION", "PATCH", "OTHER", "TOPICAL")) {
			mockMvc.perform(patch("/api/v1/profiles/{profileId}/medications/{medicationId}",
							ownerProfile.getId(), topicalMedId)
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content("{\"administrationRoute\":\"" + route + "\"}"))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.data.administrationRoute").value(route));
		}

		// 4. 5종 응답 DTO 전파 확인 (Medication 목록/상세, Schedule, IntakeLog, PrnIntakeLog, MedicalSummaryReport)
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/{medicationId}",
						ownerProfile.getId(), topicalMedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"))
				.andExpect(jsonPath("$.data.dosageUnit").value("GRAM"));

		String scheduleBody = String.format("""
				{
				  "medicationId": %d,
				  "scheduleType": "EXACT_TIME",
				  "mealTiming": "ANYTIME",
				  "customPlannedTime": "09:00",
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

		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("date", LocalDate.now(KST).toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.logs[0].administrationRoute").value("TOPICAL"));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"medicationId\":" + topicalMedId + ",\"dosageAmount\":1.00}"))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.administrationRoute").value("TOPICAL"));

		String reportJson = mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary",
						ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("days", "30"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode activeMeds = jsonMapper.readTree(reportJson).path("data").path("activeMedications");
		assertThat(activeMeds.size()).isEqualTo(2);
		for (JsonNode med : activeMeds) {
			long id = med.path("medicationId").asLong();
			if (id == oralMedId) {
				assertThat(med.path("administrationRoute").asString()).isEqualTo("ORAL");
			} else if (id == topicalMedId) {
				assertThat(med.path("administrationRoute").asString()).isEqualTo("TOPICAL");
			}
		}
	}

	@Test
	@DisplayName("QA-E2E-3: 비경구 단건·Snooze·미복용(MISSED)·대리 완료(단건/배치 비경구 vs 혼재) Web Push 문구 분기 검증")
	void qaWebPushWordingAcrossReminderSnoozeMissedAndCaregiverTaken() throws Exception {
		OffsetDateTime now = OffsetDateTime.now(KST).withSecond(0).withNano(0);
		LocalDate today = now.toLocalDate();

		Medication inhaler = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("벤토린흡입기")
				.dosageAmount(new BigDecimal("2.00"))
				.dosageUnit(DosageUnit.PUFF)
				.administrationRoute(AdministrationRoute.INHALATION)
				.build());
		Medication patchMed = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("관절파스")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.PATCH)
				.administrationRoute(AdministrationRoute.PATCH)
				.build());
		Medication oralMed = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("혈압약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.administrationRoute(AdministrationRoute.ORAL)
				.build());

		// 1. 비경구 단건 정시 알림 -> "사용 시간입니다."
		saveLog(inhaler, today, now, IntakeStatus.PENDING, null);
		// 2. 비경구 단건 Snooze 알림 -> "사용 확인을 잊지 마세요."
		saveLog(patchMed, today, now.minusMinutes(20), IntakeStatus.SNOOZED, now);

		int reminderSent = intakeNotificationBatchService.processDueReminders(now);
		assertThat(reminderSent).isEqualTo(2);
		assertThat(capturedPushPayloads)
				.anySatisfy(p -> assertThat(p.body()).contains("벤토린흡입기").contains("사용 시간입니다."))
				.anySatisfy(p -> assertThat(p.body()).contains("관절파스").contains("사용 확인을 잊지 마세요."));

		// 3. 비경구 단건 MISSED 보호자 알림 -> "사용을 아직 완료하지 않았습니다."
		capturedPushPayloads.clear();
		saveLog(inhaler, today, now.minusMinutes(90), IntakeStatus.PENDING, null);
		int missedCount = intakeNotificationBatchService.processMissedIntakeLogs(now);
		assertThat(missedCount).isGreaterThanOrEqualTo(1);
		assertThat(capturedPushPayloads)
				.anySatisfy(p -> assertThat(p.body()).contains("벤토린흡입기").contains("사용을 아직 완료하지 않았습니다."));

		// 4. 대리 복약 완료(CAREGIVER_TAKEN_ALERT): 전원 비경구 batch-status -> "사용을 ... 완료 기록했습니다."
		capturedPushPayloads.clear();
		IntakeLog nonOralLog1 = saveLog(inhaler, today.minusDays(1), now.minusDays(1), IntakeStatus.PENDING, null);
		IntakeLog nonOralLog2 = saveLog(patchMed, today.minusDays(1), now.minusDays(1), IntakeStatus.PENDING, null);
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"logIds\":[" + nonOralLog1.getId() + "," + nonOralLog2.getId() + "],\"status\":\"TAKEN\"}"))
				.andExpect(status().isOk());
		assertThat(capturedPushPayloads)
				.anySatisfy(p -> assertThat(p.body()).contains("사용을 QA보호자님이 완료 기록했습니다."));

		// 5. 대리 복약 완료(CAREGIVER_TAKEN_ALERT): 경구+비경구 혼재 batch-status -> "복약을 ... 완료 기록했습니다."
		capturedPushPayloads.clear();
		IntakeLog mixedOral = saveLog(oralMed, today.minusDays(2), now.minusDays(2), IntakeStatus.PENDING, null);
		IntakeLog mixedNonOral = saveLog(patchMed, today.minusDays(2), now.minusDays(2), IntakeStatus.PENDING, null);
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/batch-status", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"logIds\":[" + mixedOral.getId() + "," + mixedNonOral.getId() + "],\"status\":\"TAKEN\"}"))
				.andExpect(status().isOk());
		assertThat(capturedPushPayloads)
				.anySatisfy(p -> assertThat(p.body()).contains("복약을 QA보호자님이 완료 기록했습니다."));
	}

	private IntakeLog saveLog(
			Medication medication,
			LocalDate scheduledDate,
			OffsetDateTime scheduledDateTime,
			IntakeStatus status,
			OffsetDateTime snoozedUntil
	) {
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(ownerProfile)
				.medication(medication)
				.scheduleType(ScheduleType.EXACT_TIME)
				.mealTiming(MealTiming.ANYTIME)
				.plannedTime(LocalTime.of(9, 0))
				.daysOfWeekMask("1111111")
				.startDate(scheduledDate.minusDays(1))
				.alarmEnabled(true)
				.active(true)
				.build());
		IntakeLog log = IntakeLog.builder()
				.profile(ownerProfile)
				.medication(medication)
				.schedule(schedule)
				.scheduledDate(scheduledDate)
				.scheduledDateTime(scheduledDateTime)
				.status(status)
				.nextSnoozeAt(snoozedUntil)
				.snoozeCount(status == IntakeStatus.SNOOZED ? 1 : 0)
				.build();
		return intakeLogRepository.save(log);
	}
}
