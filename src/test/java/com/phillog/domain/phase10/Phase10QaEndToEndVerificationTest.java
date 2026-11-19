package com.phillog.domain.phase10;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.intake.repository.PrnIntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRefillLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.PushSendStatus;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.WebPushSender;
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
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.security.JwtTokenProvider;
import com.phillog.global.security.TokenRevocationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * TASK-P10-QA-01 독립 QA E2E 교차 검증 테스트:
 * 1) PRN 최소 간격(3h59m 차단 / 4h00m 통과)·America/New_York 타임존 당일 경계·수량 하한 0.00·삭제 404/RBAC·인앱 알림함 연동
 * 2) 리필(updateTotalQuantity=false, remainingQuantity=null 초기화)·INTERVAL_HOURS+요일 마스크 D-Day 예측·PRN 제외·LOW_STOCK_ALERT 리셋 재발송·대시보드 연동
 * 3) 이상반응 태그 정규화/10개 초과 차단·타 프로필 intakeLogId 404·size=50 클램핑·삭제 404·보호자 회원탈퇴 후 피보호자 Phase 10 조회 API NPE 무결성
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase10QaEndToEndVerificationTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ObjectMapper objectMapper;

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
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PrnIntakeLogRepository prnIntakeLogRepository;

	@Autowired
	private MedicationRefillLogRepository medicationRefillLogRepository;

	@Autowired
	private SymptomLogRepository symptomLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@MockitoBean
	private WebPushSender webPushSender;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private TokenRevocationService tokenRevocationService;

	@BeforeEach
	void setUp() {
		symptomLogRepository.deleteAll();
		prnIntakeLogRepository.deleteAll();
		medicationRefillLogRepository.deleteAll();
		intakeLogRepository.deleteAll();
		intakeScheduleRepository.deleteAll();
		medicationRepository.deleteAll();
		profileShareRepository.deleteAll();
		notificationLogRepository.deleteAll();
		pushSubscriptionRepository.deleteAll();
		profileRepository.deleteAll();
		userRepository.deleteAll();

		lenient().when(webPushSender.send(any(), any()))
				.thenReturn(new PushSendResult(1L, "https://push.example/qa", PushSendStatus.SUCCESS, 201, null));
		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(), anyLong()))
				.thenReturn(false);
	}

	@Test
	@DisplayName("QA-E2E-1: PRN 최소 간격 경계(3h59m/4h00m), America/New_York 타임존 당일 초기화, 수량 하한 0.00 및 삭제 404/RBAC·인앱 알림함 연동")
	void prnBoundaryTimezoneQuantityFloorAndInboxIntegration() throws Exception {
		User nyOwner = saveUser("qa-ny-owner@phillog.com", "뉴욕소유자", "America/New_York", true);
		User caregiver = saveUser("qa-ny-cg@phillog.com", "뉴욕보호자", "Asia/Seoul", true);
		User viewer = saveUser("qa-ny-viewer@phillog.com", "뉴욕열람자", "Asia/Seoul", true);
		Profile nyProfile = saveProfile(nyOwner, "뉴욕본인");
		saveAcceptedShare(nyProfile, caregiver, ShareRole.CAREGIVER_EDITOR, true);
		saveAcceptedShare(nyProfile, viewer, ShareRole.VIEWER, false);

		String ownerToken = bearerToken(nyOwner);
		String caregiverToken = bearerToken(caregiver);
		String viewerToken = bearerToken(viewer);

		// 잔여 2.50정 PRN 약물 (minIntervalHours=4, maxDailyDoses=2)
		MvcResult prnMedRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "이부프로펜 400mg",
								  "groupName": "진통제",
								  "dosageAmount": 1.00,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 2.50,
								  "remainingQuantity": 2.50,
								  "prn": true,
								  "minIntervalHours": 4,
								  "maxDailyDoses": 2
								}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		long prnMedId = extractLong(prnMedRes, "medicationId");

		// 1) NY 현지 2026-11-19 10:00 EST 첫 복용 (보호자 대리 기록 -> 소유자 인앱 알림함 적재)
		MvcResult dose1 = mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T10:00:00-05:00",
								  "note": "첫 복용"
								}
								""".formatted(prnMedId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.safetyOverride").value(false))
				.andExpect(jsonPath("$.data.remainingQuantity").value(1.5))
				.andReturn();
		long dose1Id = extractLong(dose1, "prnLogId");

		// 소유자 인앱 알림함에 CAREGIVER_TAKEN_ALERT 적재 확인
		mockMvc.perform(get("/api/v1/notifications")
						.param("unreadOnly", "true")
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadCount").value(1))
				.andExpect(jsonPath("$.data.notifications.content[0].notificationType").value("CAREGIVER_TAKEN_ALERT"));

		// 2) 3시간 59분 경과(13:59 EST, force=false) -> 409 PRN_SAFETY_GUARD_TRIGGERED
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T13:59:00-05:00",
								  "force": false
								}
								""".formatted(prnMedId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRN_SAFETY_GUARD_TRIGGERED"));

		// 3) 정확히 4시간 00분 경과(14:00 EST, force=false) -> 201 Created, safetyOverride=false, 잔여 0.50
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T14:00:00-05:00",
								  "force": false
								}
								""".formatted(prnMedId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.safetyOverride").value(false))
				.andExpect(jsonPath("$.data.remainingQuantity").value(0.5));

		// 4) NY 현지 같은 날 23:30 EST (KST로는 이미 다음날 13:30) 3회차 -> NY 기준 당일 2회 도달이므로 409
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T23:30:00-05:00",
								  "force": false
								}
								""".formatted(prnMedId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRN_SAFETY_GUARD_TRIGGERED"));

		// 5) NY 현지 다음날 2026-11-20 00:01 EST -> NY 기준 새 날짜 + 10시간 경과 -> 201, 잔여 0.50 - 1.00 = 0.00 하한
		MvcResult nextDayDose = mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-20T00:01:00-05:00",
								  "force": false
								}
								""".formatted(prnMedId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.safetyOverride").value(false))
				.andExpect(jsonPath("$.data.remainingQuantity").value(0.0))
				.andReturn();
		long nextDayDoseId = extractLong(nextDayDose, "prnLogId");

		// 6) 역전 기간 조회 -> 400 COMMON_INVALID_INPUT, 정상 기간 조회 최신순(takenAt DESC)
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.param("startDate", "2026-11-20")
						.param("endDate", "2026-11-19")
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/prn", nyProfile.getId())
						.param("startDate", "2026-11-19")
						.param("endDate", "2026-11-20")
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(3))
				.andExpect(jsonPath("$.data[0].prnLogId").value(nextDayDoseId))
				.andExpect(jsonPath("$.data[2].prnLogId").value(dose1Id));

		// 7) VIEWER 삭제 차단(403), 미존재 ID 삭제(404 PRN_INTAKE_LOG_NOT_FOUND)
		mockMvc.perform(delete("/api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}",
						nyProfile.getId(), nextDayDoseId)
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}",
						nyProfile.getId(), 999999L)
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("PRN_INTAKE_LOG_NOT_FOUND"));
	}

	@Test
	@DisplayName("QA-E2E-2: 리필(null 초기화·updateTotalQuantity=false), 혼합 스케줄 D-Day, PRN 제외 및 LOW_STOCK_ALERT 리셋 재발송·대시보드 연동")
	void refillNullInitMixedScheduleDepletionAndLowStockAlertDashboardIntegration() throws Exception {
		User owner = saveUser("qa-refill-owner@phillog.com", "리필소유자", "Asia/Seoul", true);
		User viewer = saveUser("qa-refill-viewer@phillog.com", "리필열람자", "Asia/Seoul", false);
		Profile profile = saveProfile(owner, "아버지");
		saveAcceptedShare(profile, viewer, ShareRole.VIEWER, false);

		String ownerToken = bearerToken(owner);
		String viewerToken = bearerToken(viewer);

		// 정기 약물(초기 remainingQuantity=null, totalQuantity=20.00, dosageAmount=1.00)
		Medication regularMed = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("당뇨약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("20.00"))
				.remainingQuantity(null)
				.prn(false)
				.active(true)
				.build());

		// PRN 약물(remainingQuantity=1.00 -> lowStockWarning=true이지만 prn=true이므로 LOW_STOCK_ALERT 배치에서 제외)
		medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("비상해열제")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("10.00"))
				.remainingQuantity(new BigDecimal("1.00"))
				.prn(true)
				.active(true)
				.build());

		// 혼합 스케줄: INTERVAL_HOURS(12h -> 일 2.0회) + TIME_SLOT(주 7일 -> 일 1.0회) + 비활성 스케줄(제외) => 일 3.0정
		intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(regularMed)
				.scheduleType(ScheduleType.INTERVAL_HOURS)
				.intervalHours(12)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());
		intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(regularMed)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.BEDTIME)
				.mealTiming(MealTiming.ANYTIME)
				.plannedTime(LocalTime.of(22, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());
		intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(regularMed)
				.scheduleType(ScheduleType.EXACT_TIME)
				.plannedTime(LocalTime.of(14, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(false)
				.build());

		// 1) VIEWER 리필 등록 차단(403), 리필 이력 조회 허용(200)
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/{medicationId}/refill",
						profile.getId(), regularMed.getId())
						.header(HttpHeaders.AUTHORIZATION, viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "addedQuantity": 6.00
								}
								"""))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/{medicationId}/refills",
						profile.getId(), regularMed.getId())
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(0));

		// 2) remainingQuantity=null 초기 리필(addedQuantity=6.00, updateTotalQuantity=false) -> daysRemaining=6/3=2
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/{medicationId}/refill",
						profile.getId(), regularMed.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "addedQuantity": 6.00,
								  "updateTotalQuantity": false,
								  "memo": "소량 보충"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.previousRemaining").value(nullValue()))
				.andExpect(jsonPath("$.data.newRemaining").value(6.0))
				.andExpect(jsonPath("$.data.daysRemaining").value(2));

		Medication afterFirstRefill = medicationRepository.findById(regularMed.getId()).orElseThrow();
		assertThat(afterFirstRefill.getTotalQuantity()).isEqualByComparingTo("20.00");

		// 3) 09:00 KST 소진 임박 배치 -> regularMed만 대상(1건, PRN 약물 제외) & 대시보드 unreadNotificationCount=1 연동
		OffsetDateTime nineAmKst = OffsetDateTime.parse("2026-11-19T09:00:00+09:00");
		int batch1 = intakeNotificationBatchService.processLowStockAlerts(nineAmKst);
		assertThat(batch1).isEqualTo(1);

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadNotificationCount").value(1));

		// 4) 소량 재리필(addedQuantity=1.00 -> remaining=7.00 -> daysRemaining=floor(7/3)=2, lastLowStockAlertDate 리셋)
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/{medicationId}/refill",
						profile.getId(), regularMed.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "addedQuantity": 1.00,
								  "updateTotalQuantity": true,
								  "memo": "1정 추가"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.newRemaining").value(7.0))
				.andExpect(jsonPath("$.data.daysRemaining").value(2));

		// 리셋 덕분에 여전히 daysRemaining <= 3이면 재발송 가능
		int batch2 = intakeNotificationBatchService.processLowStockAlerts(nineAmKst.plusHours(1));
		assertThat(batch2).isEqualTo(1);
	}

	@Test
	@DisplayName("QA-E2E-3: 이상반응 태그 10개 초과 차단·정규화, 타 프로필 intakeLogId 404, size=50 클램핑 및 보호자 탈퇴 후 피보호자 Phase 10 API NPE 무결성")
	void symptomValidationEdgeCasesAndPostWithdrawalReadResilience() throws Exception {
		User caregiver = saveUser("qa-wd-cg@phillog.com", "탈퇴보호자", "Asia/Seoul", true);
		User owner = saveUser("qa-wd-owner@phillog.com", "유지피보호자", "Asia/Seoul", true);

		Profile caregiverProfile = saveProfile(caregiver, "보호자본인");
		Profile ownerProfile = saveProfile(owner, "피보호자본인");
		saveAcceptedShare(ownerProfile, caregiver, ShareRole.CAREGIVER_EDITOR, true);

		Medication caregiverMed = medicationRepository.save(Medication.builder()
				.profile(caregiverProfile)
				.displayName("보호자약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("10.00"))
				.prn(true)
				.active(true)
				.build());
		IntakeSchedule caregiverSchedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(caregiverProfile)
				.medication(caregiverMed)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());
		IntakeLog caregiverIntakeLog = intakeLogRepository.save(IntakeLog.builder()
				.schedule(caregiverSchedule)
				.profile(caregiverProfile)
				.medication(caregiverMed)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(OffsetDateTime.parse("2026-11-19T08:00:00+09:00"))
				.status(IntakeStatus.TAKEN)
				.build());

		Medication ownerMed = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("피보호자약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("10.00"))
				.prn(true)
				.active(true)
				.build());

		String caregiverToken = bearerToken(caregiver);
		String ownerToken = bearerToken(owner);

		// 1) 타 프로필 intakeLogId 전달 시 404 INTAKE_LOG_NOT_FOUND
		mockMvc.perform(post("/api/v1/profiles/{profileId}/symptoms", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "intakeLogId": %d,
								  "severity": "MILD",
								  "symptoms": ["어지러움"]
								}
								""".formatted(caregiverIntakeLog.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("INTAKE_LOG_NOT_FOUND"));

		// 2) 증상 태그 11개 초과 -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(post("/api/v1/profiles/{profileId}/symptoms", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "severity": "MODERATE",
								  "symptoms": ["1","2","3","4","5","6","7","8","9","10","11"]
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 3) medicationId/intakeLogId 없이 독립 증상 등록(중복/공백 태그 정규화) -> 수정 -> 삭제 -> 재삭제 404
		MvcResult standaloneSymptom = mockMvc.perform(post("/api/v1/profiles/{profileId}/symptoms",
						ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "severity": "MILD",
								  "symptoms": ["두통", " 두통 ", "   ", "어지러움"],
								  "memo": "독립 증상 기록"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.medicationId").value(nullValue()))
				.andExpect(jsonPath("$.data.symptoms.length()").value(2))
				.andExpect(jsonPath("$.data.symptoms[0]").value("두통"))
				.andExpect(jsonPath("$.data.symptoms[1]").value("어지러움"))
				.andReturn();
		long standaloneId = extractLong(standaloneSymptom, "symptomLogId");

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/symptoms/{symptomLogId}",
						ownerProfile.getId(), standaloneId)
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "severity": "SEVERE"
								}
								""".formatted(ownerMed.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.medicationId").value(ownerMed.getId()))
				.andExpect(jsonPath("$.data.severity").value("SEVERE"));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/symptoms/{symptomLogId}",
						ownerProfile.getId(), standaloneId)
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/symptoms/{symptomLogId}",
						ownerProfile.getId(), standaloneId)
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SYMPTOM_LOG_NOT_FOUND"));

		// 4) 역전 기간 400 및 size=100 -> 50 클램핑 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/symptoms", ownerProfile.getId())
						.param("startDate", "2026-11-20")
						.param("endDate", "2026-11-19")
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 5) 보호자가 피보호자 프로필에 PRN·리필·증상 3종 대리 기록 후 탈퇴 실행
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T10:00:00+09:00",
								  "note": "보호자 대리 PRN"
								}
								""".formatted(ownerMed.getId())))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/{medicationId}/refill",
						ownerProfile.getId(), ownerMed.getId())
						.header(HttpHeaders.AUTHORIZATION, caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "addedQuantity": 10.00,
								  "memo": "보호자 대리 리필"
								}
								"""))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/v1/profiles/{profileId}/symptoms", ownerProfile.getId())
						.header(HttpHeaders.AUTHORIZATION, caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "occurredAt": "2026-11-19T11:00:00+09:00",
								  "severity": "MILD",
								  "symptoms": ["졸림"],
								  "memo": "보호자 대리 증상"
								}
								""".formatted(ownerMed.getId())))
				.andExpect(status().isCreated());

		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!"
								}
								"""))
				.andExpect(status().isOk());

		// 6) 보호자 탈퇴 후 피보호자가 Phase 10 조회 API 3종 호출 시 작성자 null로 NPE 없이 200 OK 반환
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/prn", ownerProfile.getId())
						.param("startDate", "2026-11-19")
						.param("endDate", "2026-11-19")
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].checkedByUserName").value(nullValue()));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/{medicationId}/refills",
						ownerProfile.getId(), ownerMed.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].recordedByUserName").value(nullValue()));

		mockMvc.perform(get("/api/v1/profiles/{profileId}/symptoms", ownerProfile.getId())
						.param("size", "100")
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.size").value(50))
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.content[0].recordedByUserName").value(nullValue()));
	}

	private User saveUser(String email, String name, String timezone, boolean receiveLowStockAlert) {
		return userRepository.save(User.builder()
				.email(email)
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone(timezone)
				.receiveLowStockAlert(receiveLowStockAlert)
				.build());
	}

	private Profile saveProfile(User owner, String name) {
		return profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.SELF)
				.build());
	}

	private ProfileShare saveAcceptedShare(
			Profile profile,
			User sharedUser,
			ShareRole role,
			boolean receiveMissedAlert
	) {
		return profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(sharedUser)
				.shareRole(role)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(receiveMissedAlert)
				.build());
	}

	private String bearerToken(User user) {
		return "Bearer " + jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
	}

	private long extractLong(MvcResult result, String field) throws Exception {
		JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
		return root.path("data").path(field).asLong();
	}
}
