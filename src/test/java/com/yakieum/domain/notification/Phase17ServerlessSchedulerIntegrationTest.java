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
 * Phase 17 서버리스 알림 파이프라인 통합 테스트이다.
 *
 * <p>Cloud Scheduler가 호출하는 내부 트리거({@code /api/internal/scheduler/**})와 진단용 테스트 푸시 API에 대해
 * 아래 5가지 핵심 계약을 검증한다.
 * 1) {@code X-Scheduler-Secret} 헤더 누락·불일치 시 JWT 유무와 무관하게 403 Fail-Closed로 차단하고 정상 시크릿만 200으로 허용한다.
 * 2) Upstash Redis Smart Gate 히트 시 {@code IntakeLogRepository} 호출 0회(Zero-DB)로 건너뛰며 Redis 장애 시 Fail-Open으로 복구한다.
 * 3) {@code schedule.alarmEnabled=false} 또는 {@code active=false} 스케줄은 정시 알림에서 제외하고 다음 도래 시각을 캐싱한다.
 * 4) {@code daily-maintenance}·{@code low-stock} 배치를 실행하고 도메인 변경 시 {@code AFTER_COMMIT}으로 Smart Gate 캐시를 무효화한다(롤백 격리 포함).
 * 5) {@code POST /api/v1/notifications/test} 진단 발송은 방해 금지를 우회해 이력을 남기지 않고 발송하며 {@code 410 GONE} 구독을 비활성화한다.
 */
@SpringBootTest
@ActiveProfiles("test")
// 내부 스케줄러 인증용 32바이트 이상 테스트 시크릿을 고정하고 Smart Gate 캐시 경로를 활성화한다.
// 다건 MockMvc 호출 중 429 응답 간섭을 막기 위해 테스트에서는 Rate Limit을 비활성화한다.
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

		// 외부 Redis 없이 Smart Gate 조회·갱신·삭제와 분산 락(SET NX, Lua 언락)을 결정론적으로 재현하기 위해 인메모리 맵으로 스텁한다.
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

	/**
	 * 내부 스케줄러 엔드포인트가 X-Scheduler-Secret 헤더 누락·불일치를 유효한 JWT 동봉 여부와 무관하게
	 * 403 Fail-Closed로 차단하고, 시크릿 일치 시에만 JWT 없이 200으로 실행하는지 검증한다.
	 */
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

	/**
	 * Redis Smart Gate에 미래 도래 시각이 적재되어 있을 때 분산 락과 DB 조회 없이
	 * IntakeLogRepository 0회 호출(Zero-DB)로 즉시 skipped=true를 반환하는지 검증한다.
	 */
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

	/**
	 * 정시 알림 도래 시 alarmEnabled와 active가 모두 true인 스케줄만 선별 발송하고,
	 * 다음 미래 도래 시각을 Redis에 캐싱해 후속 tick을 Zero-DB로 건너뛰는지 검증한다.
	 */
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

		// 1회차 tick에서는 캐시 미스로 DB를 조회해 alarmEnabled와 active가 모두 true인 1건만 발송하고 다음 도래 시각을 캐싱한다.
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

		// 2회차 tick에서는 직전에 캐싱한 다음 도래 시각이 미래이므로 DB 조회 없이 즉시 건너뛴다.
		reset(intakeLogRepository);
		mockMvc.perform(post("/api/internal/scheduler/tick")
						.header(SecurityConfig.HEADER_SCHEDULER_SECRET, VALID_SECRET))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.skipped").value(true))
				.andExpect(jsonPath("$.data.lockAcquired").value(false));
		verifyNoInteractions(intakeLogRepository);
	}

	/**
	 * Upstash Redis 전면 장애로 예외가 발생하더라도 Smart Gate와 분산 락이 모두 Fail-Open으로 동작해
	 * 복약 알림이 누락되지 않고 정상 배치가 실행되는지 검증한다.
	 */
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

	/**
	 * daily-maintenance 트리거가 당일 복약 로그 선생성·30일 경과 알림 정리·Smart Gate 캐시 무효화를 수행하고,
	 * low-stock 트리거가 소진 임박 약물 알림을 발송하는지 검증한다.
	 */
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
		// JPA 감사 필드를 우회해 35일 전 생성 시각을 직접 기록하여 30일 경과 알림 정리 대상을 만든다.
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

	/**
	 * 프로필 미복용 임계 시간 수정, 스케줄 생성, 복약 스누즈가 AFTER_COMMIT 훅으로 Smart Gate 캐시를 무효화하되,
	 * 트랜잭션이 롤백되면 캐시를 유지해 불필요한 DB 깨움을 방지하는지 검증한다.
	 */
	@Test
	@DisplayName("스케줄·복약 스누즈·프로필 기준 시간 변경은 커밋 후(AFTER_COMMIT) Smart Gate 캐시를 무효화하고 롤백 시에는 유지한다")
	void domainMutationsInvalidateSmartGateCacheOnlyAfterCommit() {
		User owner = saveUser("invalidate@yakieum.com", "김무효화", true);
		Profile profile = saveProfile(owner, "본인", 120);
		Medication med = saveMedication(profile, "오메가3", new BigDecimal("30.00"));

		// 1. 트랜잭션이 롤백되면 AFTER_COMMIT 훅이 실행되지 않아 Smart Gate 캐시가 그대로 유지된다.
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

		// 2. 프로필의 missedThresholdMinutes 변경이 커밋되면 Smart Gate 캐시가 삭제된다.
		profileService.updateProfile(
				owner.getId(),
				profile.getId(),
				new ProfileUpdateRequest(null, null, null, null, null, null, null, null, null, null, 90)
		);
		assertThat(redisStore).doesNotContainKey(SchedulerDueCacheService.NEXT_DUE_CACHE_KEY);

		// 3. 신규 스케줄 생성이 커밋되면 다음 도래 시각 재계산을 위해 Smart Gate 캐시가 삭제된다.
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

		// 4. 복약 스누즈가 커밋되면 변경된 재알림 시각 반영을 위해 Smart Gate 캐시가 삭제된다.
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

	/**
	 * 진단용 테스트 알림 엔드포인트가 전일 방해 금지 시간대를 우회해 즉시 발송되고,
	 * notification_logs에 이력을 남기지 않으며, 410 GONE 응답을 반환한 구독만 비활성화하는지 검증한다.
	 */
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
