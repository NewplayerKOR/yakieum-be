package com.yakieum.domain.phase11;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.entity.DurContraindicatedTarget;
import com.yakieum.domain.drug.repository.DrugCacheRepository;
import com.yakieum.domain.drug.repository.DrugDurCacheRepository;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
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
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.symptom.entity.SymptomLog;
import com.yakieum.domain.symptom.entity.SymptomSeverity;
import com.yakieum.domain.symptom.repository.SymptomLogRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.TokenRevocationService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Phase 11(TASK-P11-DEV-01~02) 리포트·인사이트·데이터 백업 통합 테스트이다.
 *
 * <p>아래 3가지 사용자 기능을 End-to-End로 검증한다.
 * 1) F4 병원·약국 제출용 통합 복약 요약 리포트가 활성 약물·양방향 DUR 교차경고 중복 제거·PRN·이상반응·{@code days} 경계 및 RBAC를 충족한다.
 * 2) F10 복약 스트릭 및 취약 시간대 패턴 인사이트가 오늘 미완료 경계·최장 스트릭·슬롯별 순응도 집계 및 RBAC를 충족한다.
 * 3) F12 복약 이력 CSV/JSON 백업 내보내기가 UTF-8 BOM·CSV Injection 방어·{@code includePrn} 필터·366일 경계 및 RBAC를 충족한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase11ReportInsightsExportIntegrationTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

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

	@MockitoBean
	private TokenRevocationService tokenRevocationService;

	private User owner;
	private User viewer;
	private User outsider;
	private Profile profile;
	private String ownerToken;
	private String viewerToken;
	private String outsiderToken;

	@BeforeEach
	void setUp() {
		lenient().when(tokenRevocationService.isAccessTokenRevoked(anyLong(), anyLong())).thenReturn(false);
		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(), anyLong())).thenReturn(false);

		symptomLogRepository.deleteAll();
		prnIntakeLogRepository.deleteAll();
		medicationRefillLogRepository.deleteAll();
		intakeLogRepository.deleteAll();
		intakeScheduleRepository.deleteAll();
		medicationRepository.deleteAll();
		drugDurCacheRepository.deleteAll();
		drugCacheRepository.deleteAll();
		notificationLogRepository.deleteAll();
		pushSubscriptionRepository.deleteAll();
		profileShareRepository.deleteAll();
		profileRepository.deleteAll();
		userRepository.deleteAll();

		owner = userRepository.save(User.builder()
				.email("p11-owner@yakieum.com")
				.name("김보호")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build());
		viewer = userRepository.save(User.builder()
				.email("p11-viewer@yakieum.com")
				.name("박열람")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build());
		outsider = userRepository.save(User.builder()
				.email("p11-outsider@yakieum.com")
				.name("외부인")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build());

		profile = profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.of(1955, 3, 10))
				.gender(Gender.FEMALE)
				.pregnantOrNursing(false)
				.allergyMemo("페니실린 알레르기")
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(viewer)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.inviteCode("p11-viewer-code")
				.build());

		ownerToken = jwtTokenProvider.createAccessToken(owner.getId(), owner.getEmail());
		viewerToken = jwtTokenProvider.createAccessToken(viewer.getId(), viewer.getEmail());
		outsiderToken = jwtTokenProvider.createAccessToken(outsider.getId(), outsider.getEmail());
	}

	/**
	 * F4 병원·약국 제출용 복약 요약 리포트가 양방향 병용금기 DUR 경고 중복 제거, 활성 약물·스케줄 요약,
	 * 복약률·PRN·이상반응 집계, 조회 기간(days) 상한 경계 및 RBAC를 충족하는지 검증한다.
	 */
	@Test
	@DisplayName("F4 병원·약국 제출용 복약 요약 리포트 E2E: 교차 DUR 중복 제거, PRN/이상반응 집계, days 경계 및 RBAC를 검증한다")
	void medicalSummaryReportEndToEnd() throws Exception {
		DrugCache drugA = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("P11-ITEM-A")
				.itemName("아스피린프로텍트정")
				.mainIngredient("아스피린")
				.build());
		DrugCache drugB = drugCacheRepository.save(DrugCache.builder()
				.itemSeq("P11-ITEM-B")
				.itemName("와파린정")
				.mainIngredient("와파린")
				.build());

		// A->B, B->A 양방향 병용금기를 모두 적재해 리포트 집계 시 중복 경고가 1건으로 병합되는지 검증한다(노인주의 1건 포함 총 2건).
		drugDurCacheRepository.save(DrugDurCache.builder()
				.itemSeq("P11-ITEM-A")
				.elderlyCautionContent("고령자 출혈 주의")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget("P11-ITEM-B", "와파린정", "INGR-B", "와파린", "출혈 위험", null)
				))
				.build());
		drugDurCacheRepository.save(DrugDurCache.builder()
				.itemSeq("P11-ITEM-B")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget("P11-ITEM-A", "아스피린프로텍트정", "INGR-A", "아스피린", "출혈 위험", null)
				))
				.build());

		Medication medA = medicationRepository.save(Medication.builder()
				.profile(profile).drugCache(drugA).displayName("혈전약 A").groupName("심혈관")
				.dosageAmount(new BigDecimal("1.00")).dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("20.00")).active(true).build());
		Medication medB = medicationRepository.save(Medication.builder()
				.profile(profile).drugCache(drugB).displayName("항응고제 B").groupName("심혈관")
				.dosageAmount(new BigDecimal("1.00")).dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("10.00")).active(true).build());
		Medication prnMed = medicationRepository.save(Medication.builder()
				.profile(profile).displayName("타이레놀 500mg")
				.dosageAmount(new BigDecimal("1.00")).dosageUnit(DosageUnit.TABLET)
				.prn(true).active(true).build());

		LocalDate today = LocalDate.now(KST);
		IntakeSchedule scheduleA = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile).medication(medA)
				.scheduleType(ScheduleType.TIME_SLOT).timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL).plannedTime(LocalTime.of(8, 30))
				.startDate(today.minusDays(10)).active(true).build());

		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(medA).schedule(scheduleA)
				.scheduledDate(today.minusDays(1))
				.scheduledDateTime(today.minusDays(1).atTime(8, 30).atZone(KST).toOffsetDateTime())
				.actualTakenAt(today.minusDays(1).atTime(8, 35).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN).checkedByUser(owner).build());
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(medA).schedule(scheduleA)
				.scheduledDate(today)
				.scheduledDateTime(today.atTime(8, 30).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.MISSED).build());

		prnIntakeLogRepository.save(PrnIntakeLog.builder()
				.profile(profile).medication(prnMed).checkedByUser(owner)
				.takenAt(OffsetDateTime.now(KST).minusHours(2))
				.dosageAmount(new BigDecimal("1.00")).safetyOverride(true).note("두통").build());

		symptomLogRepository.save(SymptomLog.builder()
				.profile(profile).medication(medA).recordedByUser(owner)
				.occurredAt(OffsetDateTime.now(KST).minusHours(1))
				.severity(SymptomSeverity.MILD).symptoms(List.of("속쓰림")).memo("식전 복용 후 속쓰림").build());

		// 1. VIEWER 권한으로 30일 요약 리포트를 조회해 교차 DUR 중복 제거, 복약률, PRN·증상 집계를 검증한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.param("days", "30"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.days").value(30))
				.andExpect(jsonPath("$.data.patientInfo.name").value("어머니"))
				.andExpect(jsonPath("$.data.patientInfo.allergyMemo").value("페니실린 알레르기"))
				.andExpect(jsonPath("$.data.activeMedications.length()").value(3))
				.andExpect(jsonPath("$.data.activeMedications[?(@.displayName == '혈전약 A')].scheduleSummaries[0]")
						.value(org.hamcrest.Matchers.contains("아침 식후 30분 (08:30)")))
				.andExpect(jsonPath("$.data.durWarnings.length()").value(2))
				.andExpect(jsonPath("$.data.durWarnings[0].severity").value("DANGER"))
				.andExpect(jsonPath("$.data.durWarnings[0].warningType").value("CONCOMITANT_CONTRAINDICATION"))
				.andExpect(jsonPath("$.data.adherenceSummary.totalCount").value(2))
				.andExpect(jsonPath("$.data.adherenceSummary.adherenceRate").value(50.0))
				.andExpect(jsonPath("$.data.recentPrnSummary.totalPrnCount").value(1))
				.andExpect(jsonPath("$.data.recentPrnSummary.byMedication[0].safetyOverrideCount").value(1))
				.andExpect(jsonPath("$.data.recentSymptoms.length()").value(1))
				.andExpect(jsonPath("$.data.recentSymptoms[0].symptoms[0]").value("속쓰림"));

		// 2. 조회 기간이 허용 상한(365일)을 초과하면 400(COMMON_INVALID_INPUT)을 반환한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("days", "366"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 3. 공유 관계가 없는 외부인의 조회 요청은 403(PROFILE_ACCESS_DENIED)으로 차단한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/reports/medical-summary", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));
	}

	/**
	 * F10 복약 스트릭 및 취약 시간대 패턴 인사이트가 당일 PENDING 미완료 로그를 연속 달성 중단으로 보지 않는 경계 규칙,
	 * 최장 스트릭, 시간대별 순응도 최저 슬롯 판별 및 외부인 RBAC 차단을 충족하는지 검증한다.
	 */
	@Test
	@DisplayName("F10 복약 스트릭 및 취약 시간대 패턴 인사이트 E2E: 오늘 미완료 경계, 최장 스트릭, 슬롯별 집계 및 RBAC를 검증한다")
	void statisticsInsightsEndToEnd() throws Exception {
		Medication med = medicationRepository.save(Medication.builder()
				.profile(profile).displayName("혈압약")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET).active(true).build());

		LocalDate today = LocalDate.now(KST);
		IntakeSchedule morning = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile).medication(med)
				.scheduleType(ScheduleType.TIME_SLOT).timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL).plannedTime(LocalTime.of(8, 0))
				.startDate(today.minusDays(10)).active(true).build());
		IntakeSchedule dinner = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile).medication(med)
				.scheduleType(ScheduleType.TIME_SLOT).timeSlot(TimeSlot.DINNER)
				.mealTiming(MealTiming.AFTER_MEAL).plannedTime(LocalTime.of(19, 0))
				.startDate(today.minusDays(10)).active(true).build());

		// D-2와 D-1을 모두 완료(TAKEN)하고 오늘은 진행 중(PENDING)이므로 currentStreakDays와 longestStreakDays는 모두 2로 계산된다.
		// MORNING(66.7%)보다 DINNER(50.0%)의 순응도가 낮으므로 weakestTimeSlot은 DINNER로 산출된다.
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(med).schedule(morning)
				.scheduledDate(today.minusDays(2))
				.scheduledDateTime(today.minusDays(2).atTime(8, 0).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN).build());
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(med).schedule(dinner)
				.scheduledDate(today.minusDays(2))
				.scheduledDateTime(today.minusDays(2).atTime(19, 0).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN).build());
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(med).schedule(morning)
				.scheduledDate(today.minusDays(1))
				.scheduledDateTime(today.minusDays(1).atTime(8, 0).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN).build());
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(med).schedule(morning)
				.scheduledDate(today)
				.scheduledDateTime(today.atTime(8, 0).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.PENDING).build());
		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(med).schedule(dinner)
				.scheduledDate(today.minusDays(3))
				.scheduledDateTime(today.minusDays(3).atTime(19, 0).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.MISSED).build());

		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/insights", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.param("startDate", today.minusDays(5).toString())
						.param("endDate", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.currentStreakDays").value(2))
				.andExpect(jsonPath("$.data.longestStreakDays").value(2))
				.andExpect(jsonPath("$.data.weakestTimeSlot").value("DINNER"))
				.andExpect(jsonPath("$.data.byTimeSlot.length()").value(2));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/insights", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));
	}

	/**
	 * F12 복약 이력 백업 내보내기가 CSV UTF-8 BOM 헤더·Excel 수식 인젝션 방어 이스케이프·쉼표 필드 인용,
	 * JSON includePrn=false 필터링, 366일 초과 범위 차단 및 외부인 RBAC 차단을 충족하는지 검증한다.
	 */
	@Test
	@DisplayName("F12 복약 이력 CSV/JSON 백업 내보내기 E2E: UTF-8 BOM, CSV Injection 방어, includePrn, 366일 경계 및 RBAC를 검증한다")
	void exportIntakeLogsEndToEnd() throws Exception {
		Medication regularMed = medicationRepository.save(Medication.builder()
				.profile(profile).displayName("혈압약").groupName("고혈압")
				.dosageAmount(new BigDecimal("1.00")).dosageUnit(DosageUnit.TABLET).active(true).build());
		Medication prnMed = medicationRepository.save(Medication.builder()
				.profile(profile).displayName("타이레놀")
				.dosageAmount(new BigDecimal("1.00")).dosageUnit(DosageUnit.TABLET).prn(true).active(true).build());

		LocalDate targetDate = LocalDate.of(2026, 11, 10);
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile).medication(regularMed)
				.scheduleType(ScheduleType.EXACT_TIME).plannedTime(LocalTime.of(8, 0))
				.startDate(targetDate).active(true).build());

		intakeLogRepository.save(IntakeLog.builder()
				.profile(profile).medication(regularMed).schedule(schedule)
				.scheduledDate(targetDate)
				.scheduledDateTime(targetDate.atTime(8, 0).atZone(KST).toOffsetDateTime())
				.actualTakenAt(targetDate.atTime(8, 5).atZone(KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN).checkedByUser(owner).note("=SUM(A1:A2)").build());

		prnIntakeLogRepository.save(PrnIntakeLog.builder()
				.profile(profile).medication(prnMed).checkedByUser(owner)
				.takenAt(targetDate.atTime(15, 0).atZone(KST).toOffsetDateTime())
				.dosageAmount(new BigDecimal("1.00")).note("두통, 식후").build());

		// 1. CSV 내보내기(bom=true, includePrn=true) 응답의 UTF-8 BOM, CSV Injection 방어 이스케이프, 정기·PRN 병합 출력을 검증한다.
		MvcResult csvResult = mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
						.param("startDate", "2026-11-01")
						.param("endDate", "2026-11-19")
						.param("format", "csv")
						.param("includePrn", "true")
						.param("bom", "true"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("text/csv;charset=UTF-8"))
				.andExpect(header().string(
						HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"yakieum-intake-" + profile.getId() + "-2026-11-01_2026-11-19.csv\""
				))
				.andReturn();

		byte[] csvBytes = csvResult.getResponse().getContentAsByteArray();
		assertThat(csvBytes[0]).isEqualTo((byte) 0xEF);
		assertThat(csvBytes[1]).isEqualTo((byte) 0xBB);
		assertThat(csvBytes[2]).isEqualTo((byte) 0xBF);
		String csvBody = new String(csvBytes, 3, csvBytes.length - 3, StandardCharsets.UTF_8);
		assertThat(csvBody).contains("'=SUM(A1:A2)");
		assertThat(csvBody).contains("\"두통, 식후\"");
		assertThat(csvBody).contains("REGULAR,2026-11-10");
		assertThat(csvBody).contains("PRN,2026-11-10");

		// 2. JSON 내보내기(includePrn=false)에서는 PRN 이력이 제외되고 정기 복약 기록만 반환되는지 확인한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("startDate", "2026-11-01")
						.param("endDate", "2026-11-19")
						.param("format", "json")
						.param("includePrn", "false"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("application/json;charset=UTF-8"))
				.andExpect(header().string(
						HttpHeaders.CONTENT_DISPOSITION,
						"attachment; filename=\"yakieum-intake-" + profile.getId() + "-2026-11-01_2026-11-19.json\""
				))
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.includePrn").value(false))
				.andExpect(jsonPath("$.data.totalCount").value(1))
				.andExpect(jsonPath("$.data.items[0].type").value("REGULAR"));

		// 3. 조회 기간이 366일을 초과하면 400(COMMON_INVALID_INPUT)으로 차단한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
						.param("startDate", "2025-11-01")
						.param("endDate", "2026-11-02")
						.param("format", "csv"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 4. 권한이 없는 외부인의 내보내기 요청은 403(PROFILE_ACCESS_DENIED)으로 차단한다.
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/export", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
						.param("startDate", "2026-11-01")
						.param("endDate", "2026-11-19"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));
	}
}
