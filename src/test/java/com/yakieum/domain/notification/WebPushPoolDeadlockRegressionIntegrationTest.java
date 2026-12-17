package com.yakieum.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.dto.IntakeStatusUpdateRequest;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.service.IntakeLogService;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.PushSendResult;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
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
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * TASK-P21-DEV-03 커넥션 풀 Self-Deadlock 회귀 방지 통합 테스트이다.
 *
 * <p>운영 기본 소형 HikariCP 풀({@code maximum-pool-size=5}) 환경에서 {@code AFTER_COMMIT} 리스너가 외부 트랜잭션의
 * JDBC 커넥션 반납 전 {@code REQUIRES_NEW} 2차 커넥션을 요구하면 풀 전체가 교착되는 Self-Deadlock이 재현될 수 있다.
 * 본 스위트는 {@code notificationExecutor}(Virtual Thread) 이관과 {@code @AwaitWebPushDispatch} 바깥 계층 완료 대기
 * 구조가 다수 동시 복약 체크 요청에서도 Self-Deadlock·타임아웃·알림 유실 없이 동작하며,
 * 트랜잭션 롤백 시에는 알림 발송과 이력 적재를 그대로 억제하는지 검증한다.
 */
@SpringBootTest
@ActiveProfiles("test")
// 운영 기본값(pool=5)과 짧은 connection-timeout(3000ms)을 부여해 Self-Deadlock 발생 시 즉시 풀 타임아웃으로 드러나도록 설정한다.
// LOCK_TIMEOUT=10000으로 행 잠금 대기와 풀 고갈을 분리하고, await-dispatch-timeout-ms=5000으로 응답 전 발송 대기를 검증한다.
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:yakieum_pool5_deadlock_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
		"spring.datasource.hikari.maximum-pool-size=5",
		"spring.datasource.hikari.connection-timeout=3000",
		"web-push.vapid.await-dispatch-timeout-ms=5000",
		"yakieum.scheduling.due-cache-enabled=false"
})
class WebPushPoolDeadlockRegressionIntegrationTest {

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
	private IntakeLogService intakeLogService;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@MockitoBean
	private WebPushSender webPushSender;

	@BeforeEach
	void setUp() {
		cleanDatabase();
		reset(webPushSender);
	}

	@AfterEach
	void tearDown() {
		cleanDatabase();
	}

	/**
	 * 커넥션 풀 크기(5)의 4배인 20개 스레드가 서로 다른 복약 기록을 동시에 TAKEN 체크할 때
	 * 커넥션 풀 Self-Deadlock과 타임아웃이 발생하지 않고, 서비스 반환 직후 모든 알림 발송과 이력 적재가 완료되어 있는지 검증한다.
	 */
	@Test
	@DisplayName("HikariCP(pool=5) 환경에서 보호자 알림을 유발하는 20스레드 동시 복약 체크 시 커넥션 풀 Self-Deadlock·타임아웃·알림 유실이 0건이고 응답 전 발송 완료를 보장한다")
	void concurrentIntakeChecksUnderPoolSizeFiveNeverDeadlockAndPersistAllNotifications() throws Exception {
		User owner = saveUser("owner-p21-dev03@yakieum.com", "소유자");
		User caregiver = saveUser("care-p21-dev03@yakieum.com", "보호자");

		pushSubscriptionRepository.save(PushSubscription.builder()
				.user(owner)
				.endpoint("https://fcm.googleapis.com/fcm/send/owner-p21-dev03")
				.p256dh("p256dh-owner")
				.auth("auth-owner")
				.active(true)
				.build());

		Profile profile = profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build());

		// 스레드마다 별도의 약물과 로그를 할당해 DB 행 잠금 경합을 배제하고 순수한 커넥션 풀 경합만 재현한다.
		int threadCount = 20;
		List<Long> logIds = new ArrayList<>(threadCount);
		LocalDate scheduledDate = LocalDate.of(2026, 12, 4);
		for (int i = 0; i < threadCount; i++) {
			Medication medication = medicationRepository.save(Medication.builder()
					.profile(profile)
					.displayName("혈압약-" + i)
					.dosageAmount(BigDecimal.ONE)
					.dosageUnit(DosageUnit.TABLET)
					.totalQuantity(new BigDecimal("30.00"))
					.remainingQuantity(new BigDecimal("30.00"))
					.active(true)
					.build());
			IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
					.profile(profile)
					.medication(medication)
					.scheduleType(ScheduleType.EXACT_TIME)
					.timeSlot(TimeSlot.MORNING)
					.mealTiming(MealTiming.AFTER_MEAL)
					.plannedTime(LocalTime.of(8, i))
					.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
					.startDate(scheduledDate)
					.active(true)
					.build());
			IntakeLog intakeLog = intakeLogRepository.save(IntakeLog.builder()
					.schedule(schedule)
					.profile(profile)
					.medication(medication)
					.scheduledDate(scheduledDate)
					.scheduledDateTime(OffsetDateTime.parse("2026-12-04T08:00:00+09:00").plusMinutes(i))
					.status(IntakeStatus.PENDING)
					.build());
			logIds.add(intakeLog.getId());
		}

		// 외부 Push 서버의 네트워크 왕복 지연(30ms)을 주입해 동시 커밋 직후 비동기 발송 대기 구간이 겹치는 상황을 만든다.
		AtomicInteger sentCounter = new AtomicInteger(0);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class))).thenAnswer(inv -> {
			Thread.sleep(30L);
			sentCounter.incrementAndGet();
			return PushSendResult.success(inv.getArgument(0), 201);
		});

		// CyclicBarrier로 20개 스레드를 동시에 진입시켜 풀 상한(5)을 초과하는 동시 트랜잭션과 AFTER_COMMIT 발송을 집중시킨다.
		CyclicBarrier startBarrier = new CyclicBarrier(threadCount);
		CountDownLatch doneLatch = new CountDownLatch(threadCount);
		AtomicInteger successCount = new AtomicInteger(0);
		List<Throwable> failures = new CopyOnWriteArrayList<>();

		long startedAtNanos = System.nanoTime();
		try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
			for (int i = 0; i < threadCount; i++) {
				Long targetLogId = logIds.get(i);
				executor.submit(() -> {
					try {
						startBarrier.await(5, TimeUnit.SECONDS);
						intakeLogService.updateIntakeStatus(
								caregiver.getId(),
								profile.getId(),
								targetLogId,
								new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, "동시 체크")
						);
						successCount.incrementAndGet();
					} catch (Throwable ex) {
						failures.add(ex);
					} finally {
						doneLatch.countDown();
					}
				});
			}
			assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
		}
		long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanos);

		assertThat(failures).isEmpty();
		assertThat(successCount.get()).isEqualTo(threadCount);
		// 커넥션 반납 후 응답 전 대기가 완료되므로 서비스 반환 직후 이미 20건 모두 발송·적재되어 있어야 한다.
		assertThat(sentCounter.get()).isEqualTo(threadCount);
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.getId()))
				.isEqualTo(threadCount);
		assertThat(elapsedMs).isLessThan(10_000L);
		verify(webPushSender, times(threadCount)).send(any(PushSubscription.class), any(WebPushPayload.class));
	}

	/**
	 * 비동기 발송 이관과 @AwaitWebPushDispatch 응답 전 대기 구조에서도 외부 트랜잭션이 롤백되면
	 * AFTER_COMMIT 리스너가 실행되지 않아 Web Push 발송과 인앱 알림 이력 적재가 모두 차단되는지 검증한다.
	 */
	@Test
	@DisplayName("트랜잭션 롤백 시에는 커넥션 분리 구조에서도 Web Push 발송 및 인앱 알림 적재가 전혀 실행되지 않는다")
	void rollbackTransactionStillSuppressesNotificationAndPush() {
		User owner = saveUser("owner-rb-dev03@yakieum.com", "소유자");
		User caregiver = saveUser("care-rb-dev03@yakieum.com", "보호자");

		pushSubscriptionRepository.save(PushSubscription.builder()
				.user(owner)
				.endpoint("https://fcm.googleapis.com/fcm/send/owner-rb-dev03")
				.p256dh("p256dh-rb")
				.auth("auth-rb")
				.active(true)
				.build());

		Profile profile = profileRepository.save(Profile.builder()
				.ownerUser(owner)
				.name("아버지")
				.relationship(RelationshipType.PARENT)
				.build());

		profileShareRepository.save(ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build());

		Medication medication = medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName("당뇨약")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("20.00"))
				.active(true)
				.build());
		IntakeSchedule schedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(medication)
				.scheduleType(ScheduleType.EXACT_TIME)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 12, 4))
				.active(true)
				.build());
		IntakeLog log = intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(LocalDate.of(2026, 12, 4))
				.scheduledDateTime(OffsetDateTime.parse("2026-12-04T08:00:00+09:00"))
				.status(IntakeStatus.PENDING)
				.build());

		transactionTemplate.executeWithoutResult(status -> {
			intakeLogService.updateIntakeStatus(
					caregiver.getId(),
					profile.getId(),
					log.getId(),
					new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, "롤백 검증")
			);
			status.setRollbackOnly();
		});

		assertThat(intakeLogRepository.findById(log.getId()).orElseThrow().getStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(notificationLogRepository.count()).isZero();
		verify(webPushSender, never()).send(any(), any());
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder()
				.email(email)
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build());
	}

	private void cleanDatabase() {
		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}
}
