package com.yakieum.domain.phase10;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.entity.MedicationRefillLog;
import com.yakieum.domain.medication.repository.MedicationRefillLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.PushSendStatus;
import com.yakieum.domain.notification.entity.NotificationLog;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.WebPushSender;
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
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.TokenRevocationService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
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
 * Phase 10(TASK-P10-DEV-01~03) 통합 테스트:
 * 1) PRN 필요시 복용 안전 가드(409/force=true), 비-PRN 차단(400), 수량 차감/복원, RBAC, 대리 복약 알림
 * 2) 약물 리필, 소진 D-Day 예측, 09:00 KST LOW_STOCK_ALERT 중복 방지 및 receiveLowStockAlert 토글 필터링
 * 3) 복약 이상반응·증상 메모 CRUD·필터·소속 검증·RBAC 및 회원탈퇴 Phase 10 FK 연쇄 정리
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase10PrnRefillSymptomIntegrationTest {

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
				.thenReturn(new PushSendResult(1L, "https://push.example/test", PushSendStatus.SUCCESS, 201, null));
		lenient().when(tokenRevocationService.isAccessTokenRevoked(any(), anyLong()))
				.thenReturn(false);
	}

	@Test
	@DisplayName("PRN 필요시 복용: 비-PRN 차단(400), 안전 가드(409/force=true), 수량 차감·복원, RBAC 및 대리 알림이 정상 동작한다")
	void prnLifecycleSafetyGuardRbacAndCaregiverAlert() throws Exception {
		User owner = saveUser("prn-owner@yakieum.com", "홍길동", true);
		User caregiver = saveUser("prn-caregiver@yakieum.com", "김보호", true);
		User viewer = saveUser("prn-viewer@yakieum.com", "이열람", true);
		Profile profile = saveProfile(owner, "홍길동");
		saveAcceptedShare(profile, caregiver, ShareRole.CAREGIVER_EDITOR, true);
		saveAcceptedShare(profile, viewer, ShareRole.VIEWER, false);

		String ownerToken = bearerToken(owner);
		String caregiverToken = bearerToken(caregiver);
		String viewerToken = bearerToken(viewer);

		// 정기 약물(prn=false) & PRN 약물(prn=true, minIntervalHours=4, maxDailyDoses=2) 등록
		MvcResult regularRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "혈압약",
								  "dosageAmount": 1.00,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.00,
								  "remainingQuantity": 30.00
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.prn").value(false))
				.andReturn();
		long regularMedId = extractLong(regularRes, "medicationId");

		MvcResult prnMedRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "타이레놀정 500mg",
								  "groupName": "상비약",
								  "dosageAmount": 1.00,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 10.00,
								  "remainingQuantity": 10.00,
								  "prn": true,
								  "minIntervalHours": 4,
								  "maxDailyDoses": 2
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.prn").value(true))
				.andExpect(jsonPath("$.data.minIntervalHours").value(4))
				.andExpect(jsonPath("$.data.maxDailyDoses").value(2))
				.andReturn();
		long prnMedId = extractLong(prnMedRes, "medicationId");

		// 1) 비-PRN 약물 차단 (400 MEDICATION_NOT_PRN)
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T10:00:00+09:00"
								}
								""".formatted(regularMedId)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("MEDICATION_NOT_PRN"));

		// 2) 첫 번째 PRN 복용 (보호자 대리 기록 -> 소유자에게 CAREGIVER_TAKEN_ALERT 적재)
		MvcResult firstLogRes = mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T10:00:00+09:00",
								  "note": "두통 증상"
								}
								""".formatted(prnMedId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.safetyOverride").value(false))
				.andExpect(jsonPath("$.data.remainingQuantity").value(9.0))
				.andExpect(jsonPath("$.data.checkedByUserName").value("김보호"))
				.andReturn();
		long firstLogId = extractLong(firstLogRes, "prnLogId");

		List<NotificationLog> ownerAlerts = notificationLogRepository.findAll().stream()
				.filter(n -> n.getRecipientUser().getId().equals(owner.getId())
						&& n.getNotificationType() == NotificationType.CAREGIVER_TAKEN_ALERT)
				.toList();
		assertThat(ownerAlerts).hasSize(1);

		// 3) 2시간 뒤 재복용(force=false) -> 409 PRN_SAFETY_GUARD_TRIGGERED
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T12:00:00+09:00",
								  "force": false
								}
								""".formatted(prnMedId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRN_SAFETY_GUARD_TRIGGERED"));

		// 4) 2시간 뒤 재복용(force=true) -> 201 Created, safetyOverride=true, remainingQuantity=8.0
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T12:00:00+09:00",
								  "force": true
								}
								""".formatted(prnMedId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.safetyOverride").value(true))
				.andExpect(jsonPath("$.data.remainingQuantity").value(8.0));

		// 5) 5시간 뒤 3회차 복용(force=false, maxDailyDoses=2 초과) -> 409 PRN_SAFETY_GUARD_TRIGGERED
		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "takenAt": "2026-11-19T17:30:00+09:00",
								  "force": false
								}
								""".formatted(prnMedId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("PRN_SAFETY_GUARD_TRIGGERED"));

		// 6) VIEWER RBAC 검증 (조회 200, 쓰기/삭제 403)
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.param("startDate", "2026-11-19")
						.param("endDate", "2026-11-19")
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(2));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/prn", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, viewerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d
								}
								""".formatted(prnMedId)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		// 7) PRN 기록 삭제 시 잔여 수량 복원 (8.00 -> 9.00)
		mockMvc.perform(delete("/api/v1/profiles/{profileId}/intake-logs/prn/{prnLogId}",
						profile.getId(), firstLogId)
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk());

		Medication reloaded = medicationRepository.findById(prnMedId).orElseThrow();
		assertThat(reloaded.getRemainingQuantity()).isEqualByComparingTo("9.00");
	}

	@Test
	@DisplayName("약물 리필·소진 D-Day 예측 및 09:00 KST LOW_STOCK_ALERT 중복 방지·수신 토글 필터링이 정상 동작한다")
	void refillDepletionEstimateAndLowStockAlertScheduler() throws Exception {
		User owner = saveUser("refill-owner@yakieum.com", "소유자", true);
		User caregiverEnabled = saveUser("refill-cg-on@yakieum.com", "보호자ON", true);
		User caregiverDisabled = saveUser("refill-cg-off@yakieum.com", "보호자OFF", false);
		Profile profile = saveProfile(owner, "어머니");
		saveAcceptedShare(profile, caregiverEnabled, ShareRole.CAREGIVER_EDITOR, true);
		saveAcceptedShare(profile, caregiverDisabled, ShareRole.VIEWER, true);

		Medication regularMed = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("혈압약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(new BigDecimal("2.00"))
				.prn(false)
				.active(true)
				.build());

		intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(regularMed)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());

		String ownerToken = bearerToken(owner);

		// 1) MedicationResponse에 D-Day 예측 전파 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications", profile.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].estimatedDailyConsumption").value(1.0))
				.andExpect(jsonPath("$.data[0].daysRemaining").value(2))
				.andExpect(jsonPath("$.data[0].estimatedDepletionDate").isNotEmpty());

		// 2) 09:00 KST 소진 임박 배치 1차 실행 -> 소유자 + 보호자ON 수신, 보호자OFF 제외
		OffsetDateTime nineAmKst = OffsetDateTime.parse("2026-11-19T09:00:00+09:00");
		int firstBatchCount = intakeNotificationBatchService.processLowStockAlerts(nineAmKst);
		assertThat(firstBatchCount).isEqualTo(1);

		List<Long> notifiedUserIds = notificationLogRepository.findAll().stream()
				.filter(n -> n.getNotificationType() == NotificationType.LOW_STOCK_ALERT)
				.map(n -> n.getRecipientUser().getId())
				.toList();
		assertThat(notifiedUserIds).containsExactlyInAnyOrder(owner.getId(), caregiverEnabled.getId());
		assertThat(notifiedUserIds).doesNotContain(caregiverDisabled.getId());

		// 3) 동일 일자 2차 실행 -> lastLowStockAlertDate 중복 방지(0건)
		int secondBatchCount = intakeNotificationBatchService.processLowStockAlerts(nineAmKst.plusMinutes(5));
		assertThat(secondBatchCount).isZero();

		// 4) 약물 리필 등록 -> remainingQuantity 가산(2 -> 32), lastLowStockAlertDate 리셋
		mockMvc.perform(post("/api/v1/profiles/{profileId}/medications/{medicationId}/refill",
						profile.getId(), regularMed.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "addedQuantity": 30.00,
								  "updateTotalQuantity": true,
								  "memo": "내과 정기 재처방 30일분"
								}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.previousRemaining").value(2.0))
				.andExpect(jsonPath("$.data.newRemaining").value(32.0))
				.andExpect(jsonPath("$.data.daysRemaining").value(32));

		Medication refilledMed = medicationRepository.findById(regularMed.getId()).orElseThrow();
		assertThat(refilledMed.getLastLowStockAlertDate()).isNull();
		assertThat(refilledMed.getTotalQuantity()).isEqualByComparingTo("60.00");

		// 5) 리필 이력 조회
		mockMvc.perform(get("/api/v1/profiles/{profileId}/medications/{medicationId}/refills",
						profile.getId(), regularMed.getId())
						.header(HttpHeaders.AUTHORIZATION, ownerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.length()").value(1))
				.andExpect(jsonPath("$.data[0].memo").value("내과 정기 재처방 30일분"));
	}

	@Test
	@DisplayName("이상반응·증상 메모 CRUD·필터·소속 검증 및 Phase 10 3개 테이블 보유 회원탈퇴 FK 연쇄 정리가 정상 동작한다")
	void symptomCrudAndWithdrawalPhase10FkCascadeCleanup() throws Exception {
		User userA = saveUser("withdraw-a@yakieum.com", "탈퇴회원A", true);
		User userB = saveUser("keep-b@yakieum.com", "유지회원B", true);
		User viewer = saveUser("symptom-viewer@yakieum.com", "열람자", true);

		Profile profileA = saveProfile(userA, "A본인");
		Profile profileB = saveProfile(userB, "B본인");
		saveAcceptedShare(profileB, userA, ShareRole.CAREGIVER_EDITOR, true);
		saveAcceptedShare(profileA, viewer, ShareRole.VIEWER, false);

		Medication medA = medicationRepository.save(Medication.builder()
				.profile(profileA)
				.displayName("A약물")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("10.00"))
				.prn(true)
				.active(true)
				.build());
		Medication medB = medicationRepository.save(Medication.builder()
				.profile(profileB)
				.displayName("B약물")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("10.00"))
				.prn(true)
				.active(true)
				.build());

		IntakeSchedule scheduleA = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profileA)
				.medication(medA)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());
		IntakeLog intakeLogA = intakeLogRepository.save(IntakeLog.builder()
				.schedule(scheduleA)
				.profile(profileA)
				.medication(medA)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(OffsetDateTime.parse("2026-11-19T08:30:00+09:00"))
				.status(IntakeStatus.TAKEN)
				.build());

		String tokenA = bearerToken(userA);
		String viewerToken = bearerToken(viewer);

		// 1) 타 프로필 medicationId로 증상 등록 차단 (404 MEDICATION_NOT_FOUND)
		mockMvc.perform(post("/api/v1/profiles/{profileId}/symptoms", profileA.getId())
						.header(HttpHeaders.AUTHORIZATION, tokenA)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "severity": "MILD",
								  "symptoms": ["속쓰림"]
								}
								""".formatted(medB.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("MEDICATION_NOT_FOUND"));

		// 2) 이상반응 등록 -> 조회(필터/페이징) -> 수정 -> VIEWER 쓰기 차단
		MvcResult createdSymptom = mockMvc.perform(post("/api/v1/profiles/{profileId}/symptoms", profileA.getId())
						.header(HttpHeaders.AUTHORIZATION, tokenA)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "intakeLogId": %d,
								  "occurredAt": "2026-11-19T09:15:00+09:00",
								  "severity": "MILD",
								  "symptoms": ["속쓰림", "졸림"],
								  "memo": "식전 복용 후 약한 속쓰림"
								}
								""".formatted(medA.getId(), intakeLogA.getId())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.medicationName").value("A약물"))
				.andExpect(jsonPath("$.data.symptoms.length()").value(2))
				.andReturn();
		long symptomId = extractLong(createdSymptom, "symptomLogId");

		mockMvc.perform(get("/api/v1/profiles/{profileId}/symptoms", profileA.getId())
						.param("startDate", "2026-11-19")
						.param("endDate", "2026-11-19")
						.param("medicationId", String.valueOf(medA.getId()))
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.content.length()").value(1))
				.andExpect(jsonPath("$.data.totalElements").value(1));

		mockMvc.perform(patch("/api/v1/profiles/{profileId}/symptoms/{symptomLogId}",
						profileA.getId(), symptomId)
						.header(HttpHeaders.AUTHORIZATION, tokenA)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "severity": "MODERATE",
								  "memo": "증상 지속"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.severity").value("MODERATE"))
				.andExpect(jsonPath("$.data.memo").value("증상 지속"));

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/symptoms/{symptomLogId}",
						profileA.getId(), symptomId)
						.header(HttpHeaders.AUTHORIZATION, viewerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PROFILE_ACCESS_DENIED"));

		// 3) 회원 A 소유 프로필 + 회원 B 공유 프로필 양쪽에 Phase 10 3개 테이블 데이터 적재
		prnIntakeLogRepository.save(PrnIntakeLog.builder()
				.profile(profileA)
				.medication(medA)
				.checkedByUser(userA)
				.takenAt(OffsetDateTime.parse("2026-11-19T10:00:00+09:00"))
				.dosageAmount(new BigDecimal("1.00"))
				.build());
		medicationRefillLogRepository.save(MedicationRefillLog.builder()
				.profile(profileA)
				.medication(medA)
				.recordedByUser(userA)
				.addedQuantity(new BigDecimal("10.00"))
				.previousRemaining(new BigDecimal("10.00"))
				.newRemaining(new BigDecimal("20.00"))
				.refilledAt(OffsetDateTime.parse("2026-11-19T11:00:00+09:00"))
				.build());

		PrnIntakeLog bPrn = prnIntakeLogRepository.save(PrnIntakeLog.builder()
				.profile(profileB)
				.medication(medB)
				.checkedByUser(userA)
				.takenAt(OffsetDateTime.parse("2026-11-19T10:30:00+09:00"))
				.dosageAmount(new BigDecimal("1.00"))
				.build());
		MedicationRefillLog bRefill = medicationRefillLogRepository.save(MedicationRefillLog.builder()
				.profile(profileB)
				.medication(medB)
				.recordedByUser(userA)
				.addedQuantity(new BigDecimal("5.00"))
				.previousRemaining(new BigDecimal("10.00"))
				.newRemaining(new BigDecimal("15.00"))
				.refilledAt(OffsetDateTime.parse("2026-11-19T11:30:00+09:00"))
				.build());
		SymptomLog bSymptom = symptomLogRepository.save(SymptomLog.builder()
				.profile(profileB)
				.medication(medB)
				.recordedByUser(userA)
				.occurredAt(OffsetDateTime.parse("2026-11-19T12:00:00+09:00"))
				.severity(SymptomSeverity.MILD)
				.symptoms(List.of("졸림"))
				.memo("보호자 대리 기록")
				.build());

		// 4) 회원 A 탈퇴 실행 -> 본인 소유 Phase 10 데이터 삭제 + 회원 B 프로필 이력 보존(FK NULL 해제)
		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, tokenA)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "currentPassword": "Password123!"
								}
								"""))
				.andExpect(status().isOk());

		assertThat(userRepository.findById(userA.getId())).isEmpty();
		assertThat(profileRepository.findById(profileA.getId())).isEmpty();

		PrnIntakeLog keptPrn = prnIntakeLogRepository.findById(bPrn.getId()).orElseThrow();
		MedicationRefillLog keptRefill = medicationRefillLogRepository.findById(bRefill.getId()).orElseThrow();
		SymptomLog keptSymptom = symptomLogRepository.findById(bSymptom.getId()).orElseThrow();

		assertThat(keptPrn.getCheckedByUser()).isNull();
		assertThat(keptRefill.getRecordedByUser()).isNull();
		assertThat(keptSymptom.getRecordedByUser()).isNull();
		assertThat(prnIntakeLogRepository.count()).isEqualTo(1);
		assertThat(medicationRefillLogRepository.count()).isEqualTo(1);
		assertThat(symptomLogRepository.count()).isEqualTo(1);
	}

	private User saveUser(String email, String name, boolean receiveLowStockAlert) {
		return userRepository.save(User.builder()
				.email(email)
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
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
