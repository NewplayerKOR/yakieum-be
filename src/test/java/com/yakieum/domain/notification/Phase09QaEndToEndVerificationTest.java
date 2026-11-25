package com.yakieum.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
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
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.entity.NotificationLog;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.WebPushSender;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * TASK-P09-QA-01 독립 QA 통합 E2E 검증 테스트.
 * 방해 금지 시간(주간 구간·경계 시각·비-KST 타임존·전역/공유 AND 조건),
 * CAREGIVER_TAKEN_ALERT × 인앱 이력함 × 대시보드 미읽음 건수 연계,
 * 대시보드 과거/당일 경계·nextPendingTime·회원탈퇴 격리를 교차 검증한다.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase09QaEndToEndVerificationTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

	@Autowired
	private WebApplicationContext context;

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
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private WebPushSender webPushSender;

	private MockMvc mockMvc;
	private final Map<Long, String> tokenStore = new ConcurrentHashMap<>();

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();

		tokenStore.clear();
		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();

		doAnswer(invocation -> {
			tokenStore.put(invocation.getArgument(0), invocation.getArgument(1));
			return null;
		}).when(refreshTokenRepository).save(anyLong(), anyString(), any());
		when(refreshTokenRepository.findByUserId(anyLong()))
				.thenAnswer(invocation -> Optional.ofNullable(tokenStore.get(invocation.getArgument(0))));
		doAnswer(invocation -> {
			tokenStore.remove(invocation.getArgument(0));
			return null;
		}).when(refreshTokenRepository).deleteByUserId(anyLong());

		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any()))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));
	}

	@Test
	@DisplayName("QA-1: 주간 방해 금지 경계 시각(start 포함/end 미포함), 비-KST 타임존, pushEnabled=false 차단 및 미복용 알림 AND 조건을 검증한다")
	void daytimeQuietHoursTimezoneAndMissedAlertAndCondition() throws Exception {
		AuthSession owner = signup("qa-p09-ny@phillog.com", "Password123!", "뉴욕사용자");
		AuthSession caregiver = signup("qa-p09-cg@phillog.com", "Password123!", "보호자");

		// 타임존을 America/New_York으로 변경
		mockMvc.perform(patch("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "timezone": "America/New_York"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.timezone").value("America/New_York"));

		// quietHoursEnabled=true인데 시작/종료 시각 누락 -> 400 COMMON_INVALID_INPUT
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "quietHoursEnabled": true,
								  "quietStartTime": "13:00"
								}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("COMMON_INVALID_INPUT"));

		// 주간 방해 금지(13:00~15:00) 설정
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "quietHoursEnabled": true,
								  "quietStartTime": "13:00",
								  "quietEndTime": "15:00"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.timezone").value("America/New_York"))
				.andExpect(jsonPath("$.data.quietHoursEnabled").value(true))
				.andExpect(jsonPath("$.data.quietStartTime").value("13:00:00"))
				.andExpect(jsonPath("$.data.quietEndTime").value("15:00:00"));

		registerSubscription(owner.accessToken(), "https://fcm.googleapis.com/fcm/send/qa-ny-owner");
		registerSubscription(caregiver.accessToken(), "https://fcm.googleapis.com/fcm/send/qa-ny-cg");

		Profile ownerProfile = profileRepository.findByOwnerUserIdOrderByIdAsc(owner.userId()).getFirst();
		Medication med = medicationRepository.save(Medication.builder()
				.profile(ownerProfile)
				.displayName("혈압약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build());
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(ownerProfile)
				.medication(med)
				.plannedTime(LocalTime.of(13, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());

		// 1) 뉴욕 13:00:00 (방해 금지 시작 경계 포함) -> Web Push 억제, 인앱 알림 1건 적재
		OffsetDateTime ny1300 = ZonedDateTime.of(LocalDate.of(2026, 11, 19), LocalTime.of(13, 0), NEW_YORK)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(ownerProfile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(ny1300)
				.status(IntakeStatus.PENDING)
				.build());

		intakeNotificationBatchService.processDueReminders(ny1300);
		verify(webPushSender, never()).send(any(), any());
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isEqualTo(1L);

		// 2) 뉴욕 15:00:00 (방해 금지 종료 경계 미포함) -> Web Push 발송, 인앱 알림 2건 적재
		OffsetDateTime ny1500 = ZonedDateTime.of(LocalDate.of(2026, 11, 20), LocalTime.of(15, 0), NEW_YORK)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(ownerProfile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 20))
				.scheduledDateTime(ny1500)
				.status(IntakeStatus.PENDING)
				.build());

		intakeNotificationBatchService.processDueReminders(ny1500);
		verify(webPushSender, timeout(3000)).send(any(PushSubscription.class), any());
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isEqualTo(2L);

		// 3) pushEnabled=false 전환 시 Web Push + 인앱 이력 모두 차단
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any()))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "pushEnabled": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(false));

		OffsetDateTime ny1600 = ZonedDateTime.of(LocalDate.of(2026, 11, 21), LocalTime.of(16, 0), NEW_YORK)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(ownerProfile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 21))
				.scheduledDateTime(ny1600)
				.status(IntakeStatus.PENDING)
				.build());

		intakeNotificationBatchService.processDueReminders(ny1600);
		verify(webPushSender, never()).send(any(), any());
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isEqualTo(2L);

		// 4) ProfileShare.receiveMissedAlert=true 이더라도 User.receiveMissedAlert=false이면 미복용 알림 차단(AND 조건)
		User caregiverEntity = userRepository.findById(caregiver.userId()).orElseThrow();
		profileShareRepository.save(ProfileShare.builder()
				.profile(ownerProfile)
				.sharedUser(caregiverEntity)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build());

		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiver.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "receiveMissedAlert": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.receiveMissedAlert").value(false));

		OffsetDateTime overdueBase = ZonedDateTime.of(LocalDate.of(2026, 11, 22), LocalTime.of(9, 0), KST)
				.toOffsetDateTime();
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(ownerProfile)
				.medication(med)
				.scheduledDate(LocalDate.of(2026, 11, 22))
				.scheduledDateTime(overdueBase)
				.status(IntakeStatus.PENDING)
				.build());

		intakeNotificationBatchService.processMissedIntakeLogs(overdueBase.plusMinutes(ownerProfile.getMissedThresholdMinutes() + 10L));
		verify(webPushSender, never()).send(any(), any());
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(caregiver.userId())).isZero();
	}

	@Test
	@DisplayName("QA-2: CAREGIVER_TAKEN_ALERT × 유형 토글 × 인앱 이력함(size=50 상한 클램핑) × 대시보드 unreadNotificationCount 연동을 검증한다")
	void caregiverTakenAlertPreferencesInboxAndDashboardSyncFlow() throws Exception {
		AuthSession owner = signup("qa-p09-a@phillog.com", "Password123!", "어머니계정");
		AuthSession editor = signup("qa-p09-b@phillog.com", "Password123!", "장남보호자");
		AuthSession viewerMuted = signup("qa-p09-c@phillog.com", "Password123!", "차남보호자");

		// 차남 보호자는 대리 복약 완료 알림 수신 비활성화
		mockMvc.perform(patch("/api/v1/notifications/preferences")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerMuted.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "receiveCaregiverTakenAlert": false
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.receiveCaregiverTakenAlert").value(false));

		Profile profile = profileRepository.findByOwnerUserIdOrderByIdAsc(owner.userId()).getFirst();
		User editorEntity = userRepository.findById(editor.userId()).orElseThrow();
		User viewerMutedEntity = userRepository.findById(viewerMuted.userId()).orElseThrow();

		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(editorEntity)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(viewerMutedEntity)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build());

		LocalDate today = LocalDate.now(KST);
		Medication med = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("코싹정")
				.groupName("비염약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("10.00"))
				.remainingQuantity(new BigDecimal("10.00"))
				.active(true)
				.build());
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(med)
				.plannedTime(LocalTime.of(8, 30))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today.minusDays(1))
				.active(true)
				.build());
		IntakeLog log = intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(8, 30), KST).toOffsetDateTime())
				.status(IntakeStatus.PENDING)
				.build());

		// 장남 보호자가 대리 복약 완료 체크
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profile.getId(), log.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN",
								  "note": "아침 복용 확인"
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.currentStatus").value("TAKEN"));

		// 소유자(어머니계정)는 CAREGIVER_TAKEN_ALERT 인앱 알림 1건 적재 + size=100 요청 시 50으로 상한 클램핑
		MvcResult inboxResult = mockMvc.perform(get("/api/v1/notifications")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("unreadOnly", "true")
						.param("page", "0")
						.param("size", "100"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadCount").value(1))
				.andExpect(jsonPath("$.data.notifications.size").value(50))
				.andExpect(jsonPath("$.data.notifications.content[0].notificationType").value("CAREGIVER_TAKEN_ALERT"))
				.andExpect(jsonPath("$.data.notifications.content[0].profileId").value(profile.getId()))
				.andExpect(jsonPath("$.data.notifications.content[0].payload.type").value("CAREGIVER_TAKEN_ALERT"))
				.andExpect(jsonPath("$.data.notifications.content[0].payload.intakeLogId").value(log.getId()))
				.andExpect(jsonPath("$.data.notifications.content[0].payload.checkedByUserName").value("장남보호자"))
				.andReturn();
		Long notificationId = ((Number) JsonPath.read(
				inboxResult.getResponse().getContentAsString(StandardCharsets.UTF_8),
				"$.data.notifications.content[0].notificationId"
		)).longValue();

		// 체크 본인(장남)과 receiveCaregiverTakenAlert=false(차남)는 인앱 알림 미적재
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(editor.userId())).isZero();
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(viewerMuted.userId())).isZero();

		// 대시보드 unreadNotificationCount == 1
		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadNotificationCount").value(1));

		// 타인의 read-all 호출이 소유자의 미읽음 알림에 영향을 주지 않음
		mockMvc.perform(patch("/api/v1/notifications/read-all")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + editor.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.updatedCount").value(0));
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isEqualTo(1L);

		// 미존재 notificationId 읽음 시도 -> 404 NOTIFICATION_NOT_FOUND
		mockMvc.perform(patch("/api/v1/notifications/{notificationId}/read", 9999999L)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));

		// 소유자 단건 읽음 처리 후 대시보드 unreadNotificationCount == 0 반영 확인
		mockMvc.perform(patch("/api/v1/notifications/{notificationId}/read", notificationId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.read").value(true));

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.unreadNotificationCount").value(0));
	}

	@Test
	@DisplayName("QA-3: 대시보드 과거/당일 On-Demand 경계, nextPendingTime 최소 시각 및 소멸, 회원탈퇴 시 타인 알림 격리를 검증한다")
	void dashboardDateBoundaryNextPendingTimeAndWithdrawIsolation() throws Exception {
		AuthSession owner = signup("qa-p09-dash@phillog.com", "Password123!", "대시보드사용자");
		AuthSession bystander = signup("qa-p09-keep@phillog.com", "Password123!", "보존사용자");

		Profile profile = profileRepository.findByOwnerUserIdOrderByIdAsc(owner.userId()).getFirst();
		User ownerEntity = userRepository.findById(owner.userId()).orElseThrow();
		User bystanderEntity = userRepository.findById(bystander.userId()).orElseThrow();

		LocalDate today = LocalDate.now(KST);
		LocalDate pastDate = today.minusDays(3);

		Medication med = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("종합비타민")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("20.00"))
				.active(true)
				.build());

		IntakeSchedule s1 = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(med)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(pastDate.minusDays(5))
				.active(true)
				.build());
		IntakeSchedule s2 = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(med)
				.plannedTime(LocalTime.of(13, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(pastDate.minusDays(5))
				.active(true)
				.build());
		IntakeSchedule s3 = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(med)
				.plannedTime(LocalTime.of(19, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(pastDate.minusDays(5))
				.active(true)
				.build());

		// 1) 과거 일자 조회 시 On-Demand 로그가 생성되지 않아야 함
		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("date", pastDate.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.date").value(pastDate.toString()))
				.andExpect(jsonPath("$.data.profiles[0].totalCount").value(0));
		assertThat(intakeLogRepository.count()).isZero();

		// 2) 당일 로그: 08:00 TAKEN, 13:00 SNOOZED, 19:00 PENDING -> nextPendingTime은 13:00
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(s1)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(8, 0), KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN)
				.build());
		IntakeLog snoozedLog = intakeLogRepository.save(IntakeLog.builder()
				.schedule(s2)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(13, 0), KST).toOffsetDateTime())
				.status(IntakeStatus.SNOOZED)
				.build());
		IntakeLog pendingLog = intakeLogRepository.save(IntakeLog.builder()
				.schedule(s3)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(19, 0), KST).toOffsetDateTime())
				.status(IntakeStatus.PENDING)
				.build());

		String expectedNext1300 = ZonedDateTime.of(today, LocalTime.of(13, 0), KST)
				.toOffsetDateTime()
				.format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME);
		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalPendingCount").value(2))
				.andExpect(jsonPath("$.data.profiles[0].totalCount").value(3))
				.andExpect(jsonPath("$.data.profiles[0].takenCount").value(1))
				.andExpect(jsonPath("$.data.profiles[0].snoozedCount").value(1))
				.andExpect(jsonPath("$.data.profiles[0].pendingCount").value(1))
				.andExpect(jsonPath("$.data.profiles[0].adherenceRate").value(33.3))
				.andExpect(jsonPath("$.data.profiles[0].nextPendingTime").value(expectedNext1300));

		// 3) SNOOZED -> TAKEN, PENDING -> SKIPPED 처리 후 nextPendingTime == null, adherenceRate == 66.7
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profile.getId(), snoozedLog.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\": \"TAKEN\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status", profile.getId(), pendingLog.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\": \"SKIPPED\"}"))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("date", today.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalPendingCount").value(0))
				.andExpect(jsonPath("$.data.profiles[0].takenCount").value(2))
				.andExpect(jsonPath("$.data.profiles[0].skippedCount").value(1))
				.andExpect(jsonPath("$.data.profiles[0].adherenceRate").value(66.7))
				.andExpect(jsonPath("$.data.profiles[0].nextPendingTime").doesNotExist());

		// 4) 회원탈퇴 시 본인 notification_logs만 삭제되고 타인(bystander) 알림 이력은 무손실 보존
		notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(ownerEntity)
				.profileId(profile.getId())
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("탈퇴 대상 알림")
				.body("삭제 대상")
				.build());
		NotificationLog bystanderNotif = notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(bystanderEntity)
				.profileId(999L)
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("타인 알림")
				.body("보존 대상")
				.build());

		mockMvc.perform(delete("/api/v1/users/me")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"currentPassword\": \"Password123!\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true));

		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.userId())).isZero();
		assertThat(notificationLogRepository.findById(bystanderNotif.getId())).isPresent();
	}

	private AuthSession signup(String email, String password, String name) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "email": "%s",
								  "password": "%s",
								  "name": "%s"
								}
								""".formatted(email, password, name)))
				.andExpect(status().isCreated())
				.andReturn();
		String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		Long userId = ((Number) JsonPath.read(body, "$.data.userId")).longValue();
		String accessToken = JsonPath.read(body, "$.data.accessToken");
		return new AuthSession(userId, accessToken);
	}

	private void registerSubscription(String accessToken, String endpoint) throws Exception {
		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "%s",
								  "p256dh": "BIPUL12DLfytvTajnryr2PRd",
								  "auth": "FPssNDTKnInHVnd",
								  "userAgent": "QA-Agent/1.0"
								}
								""".formatted(endpoint)))
				.andExpect(status().isCreated());
	}

	private record AuthSession(Long userId, String accessToken) {
	}
}
