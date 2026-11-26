package com.yakieum.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yakieum.domain.intake.dto.IntakeSnoozeRequest;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.service.IntakeLogService;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.NotificationLog;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.notification.service.SchedulerDueCacheService;
import com.yakieum.domain.notification.service.WebPushSender;
import com.yakieum.domain.profile.dto.ProfileUpdateRequest;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileService;
import com.yakieum.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.IntakeScheduleService;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.config.SecurityConfig;
import com.yakieum.global.security.JwtTokenProvider;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/**
 * Phase 17 서버리스 알림 파이프라인 통합 테스트:
 * 1) /api/internal/scheduler/** X-Scheduler-Secret Fail-Closed(403) / 정상 시크릿(200)
 * 2) Upstash Redis Smart Gate 히트 시 Zero-DB(IntakeLogRepository 0회 호출) 및 미스·도래·Redis 장애 Fail-Open
 * 3) schedule.alarmEnabled=false / active=false 정시 알림 제외 검증
 * 4) daily-maintenance, low-stock 트리거 및 AFTER_COMMIT Smart Gate 캐시 무효화 훅(롤백 격리 포함)
 * 5) POST /api/v1/notifications/test 진단 발송(방해 금지 우회, notification_logs 미적재, 410 GONE 비활성화)
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
		"yakieum.scheduling.trigger-secret=phase17-test-secret-key-at-least-32-bytes",
		"yakieum.scheduling.due-cache-enabled=true",
		"yakieum.rate-limit.enabled=false"
})
class Phase17ServerlessSchedulerIntegrationTest {

	private static final String VALID_SECRET = "phase17-test-secret-key-at-least-32-bytes";
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Autowired
	private WebApplicationContext context;

	@Autowired
	private JwtTokenProvider jwtTokenProvider;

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

	@MockitoSpyBean
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	@Autowired
	private IntakeScheduleService intakeScheduleService;

	@Autowired
	private IntakeLogService intakeLogService;

	@Autowired
	private ProfileService profileService;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	@Qualifier("notificationClock")
	private Clock notificationClock;

	@MockitoBean
	private StringRedisTemplate stringRedisTemplate;

	@MockitoBean
	private WebPushSender webPushSender;

	private MockMvc mockMvc;
	private ValueOperations<String, String> valueOperations;
	private final Map<String, String> redisStore = new ConcurrentHashMap<>();

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();

		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();

		redisStore.clear();
		reset(stringRedisTemplate, webPushSender, intakeLogRepository);

		valueOperations = mock(ValueOperations.class);
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
		when(valueOperations.get(anyString())).thenAnswer(inv -> redisStore.get(inv.getArgument(0)));
		doAnswer(inv -> {
			redisStore.put(inv.getArgument(0), inv.getArgument(1));
			return null;
		}).when(valueOperations).set(anyString(), anyString(), any(Duration.class));
		when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
			String key = inv.getArgument(0);
			String value = inv.getArgument(1);
			return redisStore.putIfAbsent(key, value) == null;
		});
		when(stringRedisTemplate.delete(anyString())).thenAnswer(inv -> redisStore.remove(inv.getArgument(0)) != null);
		when(stringRedisTemplate.execute(any(RedisScript.class), any(), anyString())).thenAnswer(inv -> {
			List<String> keys = inv.getArgument(1);
			if (keys != null && !keys.isEmpty()) {
				redisStore.remove(keys.getFirst());
			}
			return 1L;
		});

		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(inv -> PushSendResult.success(inv.getArgument(0), 201));
	}

	@Test
	@DisplayName("X-Scheduler-Secret 누락 또는 불일치 시 JWT 유무와 무관하게 403을 반환하고 정상 시크릿은 JWT 없이 200을 반환한다")
	void schedulerSecretEnforces403FailClosedAnd200OnMatch() throws Exception {
		User user = saveUser("sec-p17@yakieum.com", "김약이음", true);
		String jwt = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());

		mockMvc.perform(post("/api/internal/scheduler/tick"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, "wrong-secret"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, "wrong-secret"))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.success").value(false));

		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.skipped").value(false))
				.andExpect(jsonPath("$.data.lockAcquired").value(true));
	}

	@Test
	@DisplayName("Redis Smart Gate 히트 시 IntakeLogRepository 호출 0회(Zero-DB)로 즉시 skipped=true를 반환한다")
	void smartGateHitSkipsDatabaseWithZeroRepositoryCalls() throws Exception {
		long futureEpochSec = OffsetDateTime.now(notificationClock).plusMinutes(30).toEpochSecond();
		redisStore.put(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY, String.valueOf(futureEpochSec));
		reset(intakeLogRepository);

		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skipped").value(true))
				.andExpect(jsonPath("$.data.lockAcquired").value(false))
				.andExpect(jsonPath("$.data.remindersSent").value(0))
				.andExpect(jsonPath("$.data.missedCount").value(0))
				.andExpect(jsonPath("$.data.nextDueEpochSec").value(futureEpochSec));

		verifyNoInteractions(intakeLogRepository);
		verify(webPushSender, never()).send(any(), any());
	}

	@Test
	@DisplayName("정시 알림 도래 시 alarmEnabled=true·active=true 스케줄만 발송하고 다음 도래 시각을 캐싱해 후속 tick을 Zero-DB 스킵한다")
	void tickFiltersAlarmEnabledAndCachesNextDueForSubsequentSkip() throws Exception {
		User owner = saveUser("alarm-filter@yakieum.com", "김알람", true);
		saveSubscription(owner, "https://fcm.googleapis.com/fcm/send/alarm-filter");
		Profile profile = saveProfile(owner, "본인", 120);
		Medication med = saveMedication(profile, "혈압약", new BigDecimal("30.00"));

		OffsetDateTime now = OffsetDateTime.now(notificationClock);
		OffsetDateTime dueTime = now.minusMinutes(2);
		OffsetDateTime futureTime = now.plusHours(2);

		IntakeSchedule enabledSchedule = saveSchedule(profile, med, dueTime.toLocalTime(), true, true);
		IntakeSchedule mutedSchedule = saveSchedule(profile, med, dueTime.toLocalTime(), false, true);
		IntakeSchedule inactiveSchedule = saveSchedule(profile, med, dueTime.toLocalTime(), true, false);
		IntakeSchedule futureSchedule = saveSchedule(profile, med, futureTime.toLocalTime(), true, true);

		IntakeLog enabledLog = saveLog(enabledSchedule, profile, med, dueTime);
		IntakeLog mutedLog = saveLog(mutedSchedule, profile, med, dueTime);
		IntakeLog inactiveLog = saveLog(inactiveSchedule, profile, med, dueTime);
		saveLog(futureSchedule, profile, med, futureTime);

		// 1회차 tick: 캐시 미스 -> DB 실행 -> alarmEnabled=true & active=true 1건만 발송 + 다음 도래 시각 캐싱
		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skipped").value(false))
				.andExpect(jsonPath("$.data.lockAcquired").value(true))
				.andExpect(jsonPath("$.data.remindersSent").value(1))
				.andExpect(jsonPath("$.data.missedCount").value(0))
				.andExpect(jsonPath("$.data.nextDueEpochSec").isNumber());

		assertThat(intakeLogRepository.findById(enabledLog.getId()).orElseThrow().isReminderSent()).isTrue();
		assertThat(intakeLogRepository.findById(mutedLog.getId()).orElseThrow().isReminderSent()).isFalse();
		assertThat(intakeLogRepository.findById(inactiveLog.getId()).orElseThrow().isReminderSent()).isFalse();
		verify(webPushSender, times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
		assertThat(redisStore).containsKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);

		// 2회차 tick: 방금 캐싱된 다음 도래 시각이 미래이므로 Zero-DB 스킵
		reset(intakeLogRepository);
		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skipped").value(true))
				.andExpect(jsonPath("$.data.lockAcquired").value(false));
		verifyNoInteractions(intakeLogRepository);
	}

	@Test
	@DisplayName("Redis 전면 장애 시 Smart Gate와 분산 락이 모두 Fail-Open으로 동작해 정상 배치를 실행한다")
	void tickExecutesBatchViaFailOpenWhenRedisThrowsException() throws Exception {
		User owner = saveUser("failopen@yakieum.com", "김장애", true);
		saveSubscription(owner, "https://fcm.googleapis.com/fcm/send/failopen");
		Profile profile = saveProfile(owner, "본인", 120);
		Medication med = saveMedication(profile, "비타민D", new BigDecimal("20.00"));
		OffsetDateTime dueTime = OffsetDateTime.now(notificationClock).minusMinutes(1);
		IntakeSchedule schedule = saveSchedule(profile, med, dueTime.toLocalTime(), true, true);
		IntakeLog dueLog = saveLog(schedule, profile, med, dueTime);

		when(stringRedisTemplate.opsForValue()).thenThrow(new RuntimeException("Upstash connection refused"));

		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skipped").value(false))
				.andExpect(jsonPath("$.data.lockAcquired").value(true))
				.andExpect(jsonPath("$.data.remindersSent").value(1));

		assertThat(intakeLogRepository.findById(dueLog.getId()).orElseThrow().isReminderSent()).isTrue();
		verify(webPushSender, times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
	}

	@Test
	@DisplayName("daily-maintenance는 당일 로그 선생성·30일 경과 알림 정리·Smart Gate 캐시 무효화를 수행하고 low-stock은 소진 임박 알림을 발송한다")
	void dailyMaintenanceAndLowStockTriggersExecuteBatches() throws Exception {
		User owner = saveUser("daily-p17@yakieum.com", "김유지", true);
		saveSubscription(owner, "https://fcm.googleapis.com/fcm/send/daily-p17");
		Profile profile = saveProfile(owner, "본인", 120);
		Medication lowStockMed = saveMedication(profile, "소진임박약", new BigDecimal("2.00"));
		saveSchedule(profile, lowStockMed, LocalTime.of(8, 0), true, true);

		NotificationLog oldNotification = notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(owner)
				.profileId(profile.getId())
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("오래된 알림")
				.body("35일 전 알림")
				.read(true)
				.build());
		jdbcTemplate.update(
				"UPDATE notification_logs SET created_at = ? WHERE id = ?",
				OffsetDateTime.now(notificationClock).minusDays(35),
				oldNotification.getId()
		);

		redisStore.put(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY, "9999999999");

		mockMvc.perform(post("/api/internal/scheduler/daily-maintenance")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.materializedCount").value(1))
				.andExpect(jsonPath("$.data.cleanedNotificationCount").value(1));

		assertThat(redisStore).doesNotContainKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);

		mockMvc.perform(post("/api/internal/scheduler/low-stock")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.lockAcquired").value(true))
				.andExpect(jsonPath("$.data.alertCount").value(1));

		verify(webPushSender, times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
	}

	@Test
	@DisplayName("스케줄·복약 스누즈·프로필 기준 시간 변경은 커밋 후(AFTER_COMMIT) Smart Gate 캐시를 무효화하고 롤백 시에는 유지한다")
	void domainMutationsInvalidateSmartGateCacheOnlyAfterCommit() {
		User owner = saveUser("invalidate@yakieum.com", "김무효화", true);
		Profile profile = saveProfile(owner, "본인", 120);
		Medication med = saveMedication(profile, "오메가3", new BigDecimal("30.00"));

		// 1. 롤백 트랜잭션 -> Smart Gate 캐시 유지
		redisStore.put(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY, "1800000000");
		transactionTemplate.executeWithoutResult(status -> {
			profileService.updateProfile(
					owner.getId(),
					profile.getId(),
					new ProfileUpdateRequest(null, null, null, null, null, null, null, null, null, null, 90)
			);
			status.setRollbackOnly();
		});
		assertThat(redisStore).containsKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);

		// 2. 정상 커밋(프로필 missedThresholdMinutes 수정) -> 캐시 삭제
		profileService.updateProfile(
				owner.getId(),
				profile.getId(),
				new ProfileUpdateRequest(null, null, null, null, null, null, null, null, null, null, 90)
		);
		assertThat(redisStore).doesNotContainKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);

		// 3. 스케줄 생성 -> 캐시 삭제
		redisStore.put(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY, "1800000000");
		Long scheduleId = intakeScheduleService.createSchedule(
				owner.getId(),
				profile.getId(),
				new IntakeScheduleCreateRequest(
						med.getId(),
						ScheduleType.EXACT_TIME,
						null,
						MealTiming.ANYTIME,
						LocalTime.of(9, 0),
						null,
						List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"),
						LocalDate.now(KST),
						null,
						true
				)
		).scheduleId();
		assertThat(redisStore).doesNotContainKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);

		// 4. 스누즈 -> 캐시 삭제
		IntakeLog todayLog = intakeLogRepository
				.findByScheduleIdAndScheduledDate(scheduleId, LocalDate.now(KST))
				.orElseThrow();
		redisStore.put(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY, "1800000000");
		intakeLogService.snoozeIntakeLog(
				owner.getId(),
				profile.getId(),
				todayLog.getId(),
				new IntakeSnoozeRequest(10)
		);
		assertThat(redisStore).doesNotContainKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);
	}

	@Test
	@DisplayName("POST /api/v1/notifications/test는 방해 금지 시간대에도 즉시 발송하고 notification_logs 미적재 및 410 GONE 자동 비활성화를 수행한다")
	void testNotificationEndpointDispatchesDuringQuietHoursWithoutLoggingHistoryAndDeactivatesGone() throws Exception {
		User quietUser = userRepository.save(User.builder()
				.email("test-push@yakieum.com")
				.name("김진단")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.quietHoursEnabled(true)
				.quietStartTime(LocalTime.of(0, 0))
				.quietEndTime(LocalTime.of(23, 59))
				.timezone("Asia/Seoul")
				.build());
		PushSubscription activeSub = saveSubscription(quietUser, "https://fcm.googleapis.com/fcm/send/test-ok");
		PushSubscription goneSub = saveSubscription(quietUser, "https://fcm.googleapis.com/fcm/send/test-gone");

		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class))).thenAnswer(inv -> {
			PushSubscription sub = inv.getArgument(0);
			if (sub.getId().equals(goneSub.getId())) {
				return PushSendResult.gone(sub, 410);
			}
			return PushSendResult.success(sub, 201);
		});

		String jwt = jwtTokenProvider.createAccessToken(quietUser.getId(), quietUser.getEmail());

		mockMvc.perform(post("/api/v1/notifications/test")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.data.vapidEnabled").value(false))
				.andExpect(jsonPath("$.data.pushEnabled").value(true))
				.andExpect(jsonPath("$.data.activeSubscriptionCount").value(2))
				.andExpect(jsonPath("$.data.sentCount").value(1))
				.andExpect(jsonPath("$.data.failedCount").value(0))
				.andExpect(jsonPath("$.data.goneCount").value(1));

		assertThat(notificationLogRepository.count()).isZero();
		assertThat(pushSubscriptionRepository.findById(activeSub.getId()).orElseThrow().isActive()).isTrue();
		assertThat(pushSubscriptionRepository.findById(goneSub.getId()).orElseThrow().isActive()).isFalse();
	}

	private User saveUser(String email, String name, boolean pushEnabled) {
		return userRepository.save(User.builder()
				.email(email)
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(pushEnabled)
				.timezone("Asia/Seoul")
				.build());
	}

	private PushSubscription saveSubscription(User user, String endpoint) {
		return pushSubscriptionRepository.save(PushSubscription.builder()
				.user(user)
				.endpoint(endpoint)
				.p256dh("p256dh-key")
				.auth("auth-key")
				.active(true)
				.build());
	}

	private Profile saveProfile(User owner, String name, int missedThresholdMinutes) {
		return profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.SELF)
				.missedThresholdMinutes(missedThresholdMinutes)
				.build());
	}

	private Medication saveMedication(Profile profile, String displayName, BigDecimal remainingQuantity) {
		return medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(remainingQuantity)
				.active(true)
				.build());
	}

	private IntakeSchedule saveSchedule(
			Profile profile,
			Medication medication,
			LocalTime plannedTime,
			boolean alarmEnabled,
			boolean active
	) {
		return intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(medication)
				.scheduleType(ScheduleType.EXACT_TIME)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(plannedTime)
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.now(KST).minusDays(1))
				.alarmEnabled(alarmEnabled)
				.active(active)
				.build());
	}

	private IntakeLog saveLog(
			IntakeSchedule schedule,
			Profile profile,
			Medication medication,
			OffsetDateTime scheduledDateTime
	) {
		return intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(scheduledDateTime.atZoneSameInstant(KST).toLocalDate())
				.scheduledDateTime(scheduledDateTime)
				.status(IntakeStatus.PENDING)
				.build());
	}
}
