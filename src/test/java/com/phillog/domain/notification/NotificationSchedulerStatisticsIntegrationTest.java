package com.phillog.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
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
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.dto.PushSendResult;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.notification.service.IntakeNotificationBatchService;
import com.phillog.domain.notification.service.WebPushSender;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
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

/**
 * TASK-P04-QA-01: Web Push 구독·Virtual Threads 비동기 발송, 자정 선생성·정시/Snooze·미복용(MISSED) 스케줄러,
 * 보호자 케어 알림 및 월간 캘린더·순응도 통계 정합성 통합 QA 검증 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class NotificationSchedulerStatisticsIntegrationTest {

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
	private MedicationRepository medicationRepository;

	@Autowired
	private IntakeScheduleRepository intakeScheduleRepository;

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private WebPushSender webPushSender;

	private final Map<Long, String> inMemoryRefreshTokenStore = new ConcurrentHashMap<>();
	private MockMvc mockMvc;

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

		inMemoryRefreshTokenStore.clear();
		reset(refreshTokenRepository, webPushSender);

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
				.thenAnswer(invocation -> {
					PushSubscription subscription = invocation.getArgument(0);
					return PushSendResult.success(subscription, 201);
				});
	}

	@Test
	@DisplayName("PWA Web Push 구독 등록·Upsert·해제, 자정 선생성, 정시/Snooze 알림 및 GONE 만료 구독 자동 비활성화 E2E 검증")
	void webPushSubscriptionLifecycleMaterializeDueRemindersAndGoneDeactivation() throws Exception {
		// 1. 회원가입 시 생성된 기본 SELF 프로필 확인
		SignupResult owner = signupAndGetInfo("p04_owner@phillog.com", "김복용");

		// 2. PWA Web Push 구독 2건 등록 (유효 단말 + 만료 예정 단말) 및 동일 endpoint Upsert 검증
		String validEndpoint = "https://push.example.com/sub/valid-device";
		String goneEndpoint = "https://push.example.com/sub/gone-device";

		registerPushSubscription(owner.accessToken(), validEndpoint, "p256dh-old", "auth-old", "Chrome-Android");
		registerPushSubscription(owner.accessToken(), validEndpoint, "p256dh-new", "auth-new", "Chrome-Desktop");
		registerPushSubscription(owner.accessToken(), goneEndpoint, "p256dh-gone", "auth-gone", "Safari-iOS");

		PushSubscription updatedValidSub = pushSubscriptionRepository.findByEndpoint(validEndpoint).orElseThrow();
		assertThat(updatedValidSub.getP256dh()).isEqualTo("p256dh-new");
		assertThat(updatedValidSub.isActive()).isTrue();
		assertThat(pushSubscriptionRepository.findByUserIdAndActiveTrue(owner.userId())).hasSize(2);

		// 3. 약물 및 EXACT_TIME(09:00) 스케줄 등록 (오늘 포함 매일 활성)
		LocalDate today = LocalDate.now(SEOUL_ZONE);
		Long medicationId = createMedication(owner.accessToken(), owner.selfProfileId(), "혈압약(노바스크)");
		Long scheduleId = createExactTimeSchedule(owner.accessToken(), owner.selfProfileId(), medicationId, "09:00", today);

		// 스케줄 생성 시 자동 생성된 당일 로그를 삭제하여 자정 배치 선생성 동작을 독립 검증
		intakeLogRepository.deleteAllInBatch();
		assertThat(intakeLogRepository.count()).isZero();

		// 4. 자정(00:05 KST) 일일 로그 일괄 선생성 실행 및 재실행 멱등성 확인
		OffsetDateTime midnightNow = ZonedDateTime.of(today, LocalTime.of(0, 5), SEOUL_ZONE).toOffsetDateTime();
		int createdFirst = intakeNotificationBatchService.materializeDailyIntakeLogs(midnightNow);
		int createdSecond = intakeNotificationBatchService.materializeDailyIntakeLogs(midnightNow);

		assertThat(createdFirst).isEqualTo(1);
		assertThat(createdSecond).isZero();

		IntakeLog materializedLog = intakeLogRepository.findByScheduleIdAndScheduledDate(scheduleId, today).orElseThrow();
		assertThat(materializedLog.getStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(materializedLog.isReminderSent()).isFalse();

		// 5. 만료 예정 단말(goneEndpoint)에 대해서는 PushSendStatus.GONE을 반환하도록 스텁 설정
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> {
					PushSubscription sub = invocation.getArgument(0);
					if (goneEndpoint.equals(sub.getEndpoint())) {
						return PushSendResult.gone(sub, 410);
					}
					return PushSendResult.success(sub, 201);
				});

		// 6. 정시 알림 시각(09:05 KST) 도래 시 배치 실행 -> Virtual Threads 비동기 발송 및 reminderSent=true 중복 방지 검증
		OffsetDateTime onTimeNow = ZonedDateTime.of(today, LocalTime.of(9, 5), SEOUL_ZONE).toOffsetDateTime();
		int onTimeSent = intakeNotificationBatchService.processDueReminders(onTimeNow);
		int onTimeDuplicate = intakeNotificationBatchService.processDueReminders(onTimeNow);

		assertThat(onTimeSent).isEqualTo(1);
		assertThat(onTimeDuplicate).isZero();

		verify(webPushSender, timeout(3000).times(2)).send(any(PushSubscription.class), any(WebPushPayload.class));
		waitUntilSubscriptionDeactivated(goneEndpoint);

		PushSubscription deactivatedSub = pushSubscriptionRepository.findByEndpoint(goneEndpoint).orElseThrow();
		assertThat(deactivatedSub.isActive()).isFalse();

		IntakeLog afterOnTimeLog = intakeLogRepository.findById(materializedLog.getId()).orElseThrow();
		assertThat(afterOnTimeLog.isReminderSent()).isTrue();

		// 7. 다시 알림(Snooze: 10분) API 호출 후 재알림 도래 시 스누즈 알림 발송 검증
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		mockMvc.perform(post("/api/v1/profiles/{profileId}/intake-logs/{logId}/snooze",
						owner.selfProfileId(), materializedLog.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "snoozeMinutes": 10
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("SNOOZED"));

		IntakeLog snoozedLog = intakeLogRepository.findById(materializedLog.getId()).orElseThrow();
		OffsetDateTime snoozeDueTime = snoozedLog.getNextSnoozeAt().plusMinutes(1);

		int snoozeSent = intakeNotificationBatchService.processDueReminders(snoozeDueTime);
		assertThat(snoozeSent).isEqualTo(1);

		ArgumentCaptor<WebPushPayload> payloadCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(1)).send(any(PushSubscription.class), payloadCaptor.capture());
		assertThat(payloadCaptor.getValue().data().get("type")).isEqualTo("INTAKE_SNOOZE_REMINDER");

		// 8. 유효 단말 구독 해제 및 중복 해제 멱등성(200 OK) 확인
		mockMvc.perform(delete("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "%s"
								}
								""".formatted(validEndpoint)))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "%s"
								}
								""".formatted(validEndpoint)))
				.andExpect(status().isOk());

		assertThat(pushSubscriptionRepository.findByUserIdAndActiveTrue(owner.userId())).isEmpty();
	}

	@Test
	@DisplayName("유예 시간(missedThresholdMinutes) 경과 시 MISSED 자동 전환 및 receiveMissedAlert=true 보호자 대상 케어 알림 필터링 검증")
	void missedTransitionAfterThresholdAndCaregiverAlertFiltering() throws Exception {
		// 1. 소유자, 수신동의 보호자, 수신거부 보호자, 공유회수 보호자, 제3자 계정 생성 및 Push 구독 등록
		SignupResult owner = signupAndGetInfo("p04_missed_owner@phillog.com", "이부모");
		SignupResult caregiverAlertOn = signupAndGetInfo("p04_cg_on@phillog.com", "박알림수신");
		SignupResult caregiverAlertOff = signupAndGetInfo("p04_cg_off@phillog.com", "최알림거부");
		SignupResult caregiverRevoked = signupAndGetInfo("p04_cg_revoked@phillog.com", "정공유회수");
		SignupResult outsider = signupAndGetInfo("p04_outsider@phillog.com", "제3자");

		registerPushSubscription(owner.accessToken(), "https://push.example.com/owner", "k1", "a1", "UA");
		registerPushSubscription(caregiverAlertOn.accessToken(), "https://push.example.com/cg-on", "k2", "a2", "UA");
		registerPushSubscription(caregiverAlertOff.accessToken(), "https://push.example.com/cg-off", "k3", "a3", "UA");
		registerPushSubscription(caregiverRevoked.accessToken(), "https://push.example.com/cg-revoked", "k4", "a4", "UA");
		registerPushSubscription(outsider.accessToken(), "https://push.example.com/outsider", "k5", "a5", "UA");

		// 2. 프로필 missedThresholdMinutes = 30 설정
		mockMvc.perform(patch("/api/v1/profiles/{profileId}", owner.selfProfileId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "missedThresholdMinutes": 30
								}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.missedThresholdMinutes").value(30));

		// 3. 보호자 공유 초대/수락 및 공유 회수 구성
		inviteAndAccept(owner.accessToken(), caregiverAlertOn.accessToken(), owner.selfProfileId(), "CAREGIVER_EDITOR", true);
		inviteAndAccept(owner.accessToken(), caregiverAlertOff.accessToken(), owner.selfProfileId(), "VIEWER", false);
		Long revokedShareId = inviteAndAccept(owner.accessToken(), caregiverRevoked.accessToken(), owner.selfProfileId(), "VIEWER", true);

		mockMvc.perform(delete("/api/v1/profiles/{profileId}/shares/{shareId}", owner.selfProfileId(), revokedShareId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken()))
				.andExpect(status().isOk());

		// 4. 08:00 미복용 대상 스케줄 및 08:00 이미 복용 완료(TAKEN) 스케줄 생성
		LocalDate today = LocalDate.now(SEOUL_ZONE);
		Long medId = createMedication(owner.accessToken(), owner.selfProfileId(), "당뇨약(메트포르민)");
		Long missedCandidateScheduleId = createExactTimeSchedule(owner.accessToken(), owner.selfProfileId(), medId, "08:00", today);
		Long alreadyTakenScheduleId = createExactTimeSchedule(owner.accessToken(), owner.selfProfileId(), medId, "08:00", today);

		IntakeLog missedCandidateLog = intakeLogRepository.findByScheduleIdAndScheduledDate(missedCandidateScheduleId, today).orElseThrow();
		IntakeLog alreadyTakenLog = intakeLogRepository.findByScheduleIdAndScheduledDate(alreadyTakenScheduleId, today).orElseThrow();

		// 두 번째 로그는 이미 TAKEN 처리 -> Phase 08 CAREGIVER_TAKEN_ALERT가 receiveMissedAlert=true 보호자(cg-on)에게 1회 발송됨
		mockMvc.perform(patch("/api/v1/profiles/{profileId}/intake-logs/{logId}/status",
						owner.selfProfileId(), alreadyTakenLog.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "status": "TAKEN"
								}
								"""))
				.andExpect(status().isOk());

		verify(webPushSender, timeout(3000).times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));

		// 5. 유예 시간 경과 직전(08:30 KST, now == deadline -> !now.isAfter(deadline)) 배치 실행: 0건 전환
		OffsetDateTime beforeDeadline = ZonedDateTime.of(today, LocalTime.of(8, 30), SEOUL_ZONE).toOffsetDateTime();
		int missedBefore = intakeNotificationBatchService.processMissedIntakeLogs(beforeDeadline);
		assertThat(missedBefore).isZero();
		verify(webPushSender, never()).send(any(PushSubscription.class), any(WebPushPayload.class));

		// 6. 유예 시간 경과 직후(08:31 KST) 배치 실행: 미체크 1건만 MISSED 전환 + receiveMissedAlert=true 보호자 1명에게만 발송
		OffsetDateTime afterDeadline = ZonedDateTime.of(today, LocalTime.of(8, 31), SEOUL_ZONE).toOffsetDateTime();
		int missedAfter = intakeNotificationBatchService.processMissedIntakeLogs(afterDeadline);
		assertThat(missedAfter).isEqualTo(1);

		IntakeLog updatedMissedLog = intakeLogRepository.findById(missedCandidateLog.getId()).orElseThrow();
		IntakeLog updatedTakenLog = intakeLogRepository.findById(alreadyTakenLog.getId()).orElseThrow();
		assertThat(updatedMissedLog.getStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(updatedTakenLog.getStatus()).isEqualTo(IntakeStatus.TAKEN);

		ArgumentCaptor<PushSubscription> subCaptor = ArgumentCaptor.forClass(PushSubscription.class);
		ArgumentCaptor<WebPushPayload> payloadCaptor = ArgumentCaptor.forClass(WebPushPayload.class);
		verify(webPushSender, timeout(3000).times(1)).send(subCaptor.capture(), payloadCaptor.capture());

		assertThat(subCaptor.getValue().getEndpoint()).isEqualTo("https://push.example.com/cg-on");
		assertThat(payloadCaptor.getValue().data().get("type")).isEqualTo("CAREGIVER_MISSED_ALERT");
		assertThat(payloadCaptor.getValue().data().get("intakeLogId")).isEqualTo(missedCandidateLog.getId());
	}

	@Test
	@DisplayName("월간 복약 캘린더 배지·달성률 및 기간별 전체·약물별 순응도 통계 정합성과 RBAC 접근 제어 검증")
	void monthlyCalendarAndAdherenceStatisticsAccuracyWithRbac() throws Exception {
		SignupResult owner = signupAndGetInfo("p04_stat_owner@phillog.com", "김통계");
		SignupResult viewer = signupAndGetInfo("p04_stat_viewer@phillog.com", "박열람");
		SignupResult outsider = signupAndGetInfo("p04_stat_outsider@phillog.com", "최외부");

		inviteAndAccept(owner.accessToken(), viewer.accessToken(), owner.selfProfileId(), "VIEWER", false);

		Long medAId = createMedication(owner.accessToken(), owner.selfProfileId(), "비타민C");
		Long medBId = createMedication(owner.accessToken(), owner.selfProfileId(), "오메가3");

		// 기준 월: 현재 월의 1일~3일 (예: 이번 달 1, 2, 3일)
		LocalDate monthStart = LocalDate.now(SEOUL_ZONE).withDayOfMonth(1);
		LocalDate day1 = monthStart;
		LocalDate day2 = monthStart.plusDays(1);
		LocalDate day3 = monthStart.plusDays(2);

		Long schedAId = createExactTimeSchedule(owner.accessToken(), owner.selfProfileId(), medAId, "08:00", day1);
		Long schedBId = createExactTimeSchedule(owner.accessToken(), owner.selfProfileId(), medBId, "20:00", day1);

		// 스케줄 생성 시 당일 로그가 자동 생성되었을 수 있으므로 초기화 후 3일치 테스트 로그를 정확히 적재
		intakeLogRepository.deleteAllInBatch();

		Profile profile = profileRepository.findById(owner.selfProfileId()).orElseThrow();
		Medication medA = medicationRepository.findById(medAId).orElseThrow();
		Medication medB = medicationRepository.findById(medBId).orElseThrow();
		IntakeSchedule schedA = intakeScheduleRepository.findById(schedAId).orElseThrow();
		IntakeSchedule schedB = intakeScheduleRepository.findById(schedBId).orElseThrow();

		List<IntakeLog> testLogs = new ArrayList<>();
		// Day 1: A=TAKEN, B=TAKEN -> ALL_TAKEN (100.0%)
		testLogs.add(buildLog(schedA, profile, medA, day1, LocalTime.of(8, 0), IntakeStatus.TAKEN));
		testLogs.add(buildLog(schedB, profile, medB, day1, LocalTime.of(20, 0), IntakeStatus.TAKEN));
		// Day 2: A=TAKEN, B=MISSED -> HAS_MISSED (50.0%)
		testLogs.add(buildLog(schedA, profile, medA, day2, LocalTime.of(8, 0), IntakeStatus.TAKEN));
		testLogs.add(buildLog(schedB, profile, medB, day2, LocalTime.of(20, 0), IntakeStatus.MISSED));
		// Day 3: A=SKIPPED, B=PENDING -> PARTIAL (0.0%)
		testLogs.add(buildLog(schedA, profile, medA, day3, LocalTime.of(8, 0), IntakeStatus.SKIPPED));
		testLogs.add(buildLog(schedB, profile, medB, day3, LocalTime.of(20, 0), IntakeStatus.PENDING));
		intakeLogRepository.saveAll(testLogs);

		// 1. 월간 복약 캘린더 조회 (VIEWER 허용 확인 포함)
		mockMvc.perform(get("/api/v1/profiles/{profileId}/intake-logs/calendar", owner.selfProfileId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + viewer.accessToken())
						.param("year", String.valueOf(monthStart.getYear()))
						.param("month", String.valueOf(monthStart.getMonthValue())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profileId").value(owner.selfProfileId()))
				.andExpect(jsonPath("$.data.days.length()").value(monthStart.lengthOfMonth()))
				.andExpect(jsonPath("$.data.days[0].dailyBadge").value("ALL_TAKEN"))
				.andExpect(jsonPath("$.data.days[0].adherenceRate").value(100.0))
				.andExpect(jsonPath("$.data.days[1].dailyBadge").value("HAS_MISSED"))
				.andExpect(jsonPath("$.data.days[1].missedCount").value(1))
				.andExpect(jsonPath("$.data.days[1].adherenceRate").value(50.0))
				.andExpect(jsonPath("$.data.days[2].dailyBadge").value("PARTIAL"))
				.andExpect(jsonPath("$.data.days[2].skippedCount").value(1))
				.andExpect(jsonPath("$.data.days[2].adherenceRate").value(0.0))
				.andExpect(jsonPath("$.data.days[3].dailyBadge").value("NONE"));

		// 2. 기간별 전체·약물별 복약 순응도 통계 리포트 조회 (전체 3/6 = 50.0%, 비타민C 2/3 = 66.7%, 오메가3 1/3 = 33.3%)
		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/adherence", owner.selfProfileId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + owner.accessToken())
						.param("startDate", day1.toString())
						.param("endDate", day3.toString()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.totalScheduledCount").value(6))
				.andExpect(jsonPath("$.data.takenCount").value(3))
				.andExpect(jsonPath("$.data.missedCount").value(1))
				.andExpect(jsonPath("$.data.skippedCount").value(1))
				.andExpect(jsonPath("$.data.overallAdherenceRate").value(50.0))
				.andExpect(jsonPath("$.data.byMedication.length()").value(2))
				.andExpect(jsonPath("$.data.byMedication[0].displayName").value("비타민C"))
				.andExpect(jsonPath("$.data.byMedication[0].adherenceRate").value(66.7))
				.andExpect(jsonPath("$.data.byMedication[1].displayName").value("오메가3"))
				.andExpect(jsonPath("$.data.byMedication[1].adherenceRate").value(33.3));

		// 3. 제3자 비인가 사용자 접근 시 403 FORBIDDEN 차단 확인
		mockMvc.perform(get("/api/v1/profiles/{profileId}/statistics/adherence", owner.selfProfileId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + outsider.accessToken())
						.param("startDate", day1.toString())
						.param("endDate", day3.toString()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value(ErrorCode.PROFILE_ACCESS_DENIED.getCode()));
	}

	private IntakeLog buildLog(
			IntakeSchedule schedule,
			Profile profile,
			Medication medication,
			LocalDate date,
			LocalTime time,
			IntakeStatus status
	) {
		return IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(date)
				.scheduledDateTime(ZonedDateTime.of(date, time, SEOUL_ZONE).toOffsetDateTime())
				.status(status)
				.build();
	}

	private void waitUntilSubscriptionDeactivated(String endpoint) throws InterruptedException {
		for (int i = 0; i < 30; i++) {
			PushSubscription sub = pushSubscriptionRepository.findByEndpoint(endpoint).orElseThrow();
			if (!sub.isActive()) {
				return;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("만료된 Web Push 구독이 비동기 처리 후에도 비활성화되지 않았습니다: " + endpoint);
	}

	private SignupResult signupAndGetInfo(String email, String name) throws Exception {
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
		return new SignupResult(
				readLong(result, "$.data.userId"),
				readLong(result, "$.data.defaultProfileId"),
				readString(result, "$.data.accessToken")
		);
	}

	private void registerPushSubscription(
			String accessToken,
			String endpoint,
			String p256dh,
			String auth,
			String userAgent
	) throws Exception {
		mockMvc.perform(post("/api/v1/notifications/subscriptions")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "endpoint": "%s",
								  "p256dh": "%s",
								  "auth": "%s",
								  "userAgent": "%s"
								}
								""".formatted(endpoint, p256dh, auth, userAgent)))
				.andExpect(status().isCreated());
	}

	private Long createMedication(String accessToken, Long profileId, String displayName) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/profiles/{profileId}/medications", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "displayName": "%s",
								  "dosageAmount": 1.0,
								  "dosageUnit": "TABLET",
								  "totalQuantity": 30.0,
								  "remainingQuantity": 30.0
								}
								""".formatted(displayName)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.medicationId");
	}

	private Long createExactTimeSchedule(
			String accessToken,
			Long profileId,
			Long medicationId,
			String plannedTime,
			LocalDate startDate
	) throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/profiles/{profileId}/schedules", profileId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "medicationId": %d,
								  "scheduleType": "EXACT_TIME",
								  "customPlannedTime": "%s",
								  "startDate": "%s",
								  "alarmEnabled": true
								}
								""".formatted(medicationId, plannedTime, startDate)))
				.andExpect(status().isCreated())
				.andReturn();
		return readLong(result, "$.data.scheduleId");
	}

	private Long inviteAndAccept(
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

		MvcResult acceptResult = mockMvc.perform(post("/api/v1/profiles/shares/accept")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caregiverToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{
								  "inviteCode": "%s"
								}
								""".formatted(inviteCode)))
				.andExpect(status().isOk())
				.andReturn();
		return readLong(acceptResult, "$.data.shareId");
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

	private record SignupResult(Long userId, Long selfProfileId, String accessToken) {
	}
}
