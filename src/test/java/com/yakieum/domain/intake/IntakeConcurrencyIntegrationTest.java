package com.yakieum.domain.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateResponse;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateResponse;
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
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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

/**
 * TASK-P21-DEV-01 멀티스레드 동시성 회귀 통합 테스트이다.
 *
 * <p>{@link IntakeLogService}의 2단계 비관적 쓰기 잠금({@code IntakeLog.id ASC -> Medication.id ASC},
 * {@code PESSIMISTIC_WRITE})이 다중 스레드 경합 환경에서 아래 4가지 불변식을 보장하는지 검증한다.
 * 1) 동일 {@code IntakeLog}에 대한 20스레드 동시 {@code TAKEN} 요청 중 정확히 1건만 성공하고 나머지 19건은
 * {@code INTAKE_INVALID_STATUS_TRANSITION}으로 거절되며 보호자 알림은 1건만 발송된다.
 * 2) 동일 {@code Medication}을 공유하는 서로 다른 10개 로그의 동시 {@code TAKEN} 요청에서
 * {@code remainingQuantity} Lost Update와 Hibernate 1차 캐시 Stale Read 오차가 0.00으로 유지된다.
 * 3) 동일 5건 {@code batch-status}의 20스레드(정순·역순 혼합) 동시 요청에서 1건만 실제 갱신되고 나머지는
 * 멱등 건너뜀 처리되며 보호자 알림이 1건만 발송된다.
 * 4) 서로 역순의 약물을 참조하는 상이 로그 집합의 동시 {@code batch-status} 요청에서 AB-BA 데드락 없이
 * 잔여 수량이 정확히 차감된다.
 */
@SpringBootTest
@ActiveProfiles("test")
// 전용 H2 DB에 LOCK_TIMEOUT=10000을 두어 20스레드 직렬 잠금 대기의 조기 오탐을 막고,
// 운영 기본값(pool=5)과 발송 완료 대기(5000ms)를 적용하되 Smart Gate 캐시는 비활성화해 DB 잠금·재고 정합성만 격리 검증한다.
@TestPropertySource(properties = {
		"spring.datasource.url=jdbc:h2:mem:yakieum_intake_conc_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
		"spring.datasource.hikari.maximum-pool-size=5",
		"spring.datasource.hikari.connection-timeout=10000",
		"web-push.vapid.await-dispatch-timeout-ms=5000",
		"yakieum.scheduling.due-cache-enabled=false"
})
class IntakeConcurrencyIntegrationTest {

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

	@MockitoBean
	private WebPushSender webPushSender;

	@BeforeEach
	void setUp() {
		cleanDatabase();
		reset(webPushSender);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(inv -> PushSendResult.success(inv.getArgument(0), 201));
	}

	@AfterEach
	void tearDown() {
		cleanDatabase();
	}

	/**
	 * 시나리오 A: 동일 복약 기록에 20개 스레드가 동시에 TAKEN 전환을 요청할 때
	 * 1단계 IntakeLog 행 잠금으로 정확히 1건만 전이되고 수량 차감과 보호자 알림이 1회만 수행되는지 검증한다.
	 */
	@Test
	@DisplayName("시나리오 A: 동일 intakeLogId에 20스레드 동시 TAKEN 요청 시 정확히 1건만 성공하고 19건은 400 전이 오류, 수량 오차 0.00, 알림 1건만 발송한다")
	void concurrentSingleStatusUpdateAllowsExactlyOneTransition() throws Exception {
		TestFixture fixture = createOwnerCaregiverFixture("conc-a");
		Medication medication = saveMedication(fixture.profile(), "혈압약", new BigDecimal("100.00"));
		IntakeSchedule schedule = saveSchedule(fixture.profile(), medication, LocalTime.of(8, 0));
		IntakeLog log = saveLog(schedule, fixture.profile(), medication, 0);

		// CyclicBarrier로 20개 스레드의 진입 시점을 정렬해 동일 IntakeLog 행 잠금 경합을 극대화한다.
		int threadCount = 20;
		CyclicBarrier barrier = new CyclicBarrier(threadCount);
		CountDownLatch doneLatch = new CountDownLatch(threadCount);
		AtomicInteger successCount = new AtomicInteger(0);
		AtomicInteger invalidTransitionCount = new AtomicInteger(0);
		List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
			for (int i = 0; i < threadCount; i++) {
				executor.submit(() -> {
					try {
						barrier.await(5, TimeUnit.SECONDS);
						intakeLogService.updateIntakeStatus(
								fixture.caregiver().getId(),
								fixture.profile().getId(),
								log.getId(),
								new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, "동시 체크")
						);
						successCount.incrementAndGet();
					} catch (BusinessException ex) {
						if (ex.getErrorCode() == ErrorCode.INTAKE_INVALID_STATUS_TRANSITION) {
							invalidTransitionCount.incrementAndGet();
						} else {
							unexpectedErrors.add(ex);
						}
					} catch (Throwable ex) {
						unexpectedErrors.add(ex);
					} finally {
						doneLatch.countDown();
					}
				});
			}
			assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(unexpectedErrors).isEmpty();
		assertThat(successCount.get()).isEqualTo(1);
		assertThat(invalidTransitionCount.get()).isEqualTo(threadCount - 1);

		Medication refreshedMed = medicationRepository.findById(medication.getId()).orElseThrow();
		assertThat(refreshedMed.getRemainingQuantity()).isEqualByComparingTo("99.00");
		assertThat(intakeLogRepository.findById(log.getId()).orElseThrow().getStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(fixture.owner().getId())).isEqualTo(1L);
		verify(webPushSender, times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
	}

	/**
	 * 시나리오 B: 동일 약물을 참조하는 서로 다른 10개 복약 기록을 10개 스레드가 동시에 TAKEN 전환할 때
	 * 2단계 Medication 행 잠금이 잔여 수량 Lost Update와 1차 캐시 Stale Read를 차단하는지 검증한다.
	 */
	@Test
	@DisplayName("시나리오 B: 동일 Medication의 상이 10개 로그를 10스레드가 동시 TAKEN 체크해도 remainingQuantity Lost Update 오차가 0.00이다")
	void concurrentDistinctLogsOfSameMedicationNeverLoseRemainingQuantity() throws Exception {
		TestFixture fixture = createOwnerCaregiverFixture("conc-b");
		Medication medication = saveMedication(fixture.profile(), "비타민D", new BigDecimal("100.00"));

		int threadCount = 10;
		List<Long> logIds = new ArrayList<>(threadCount);
		for (int i = 0; i < threadCount; i++) {
			IntakeSchedule schedule = saveSchedule(fixture.profile(), medication, LocalTime.of(8, i));
			logIds.add(saveLog(schedule, fixture.profile(), medication, i).getId());
		}

		CyclicBarrier barrier = new CyclicBarrier(threadCount);
		CountDownLatch doneLatch = new CountDownLatch(threadCount);
		Set<String> observedRemainingQuantities = ConcurrentHashMap.newKeySet();
		List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
			for (int i = 0; i < threadCount; i++) {
				Long targetLogId = logIds.get(i);
				executor.submit(() -> {
					try {
						barrier.await(5, TimeUnit.SECONDS);
						IntakeStatusUpdateResponse response = intakeLogService.updateIntakeStatus(
								fixture.caregiver().getId(),
								fixture.profile().getId(),
								targetLogId,
								new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, "동일 약물 동시 체크")
						);
						observedRemainingQuantities.add(response.medicationRemainingQuantity().stripTrailingZeros().toPlainString());
					} catch (Throwable ex) {
						unexpectedErrors.add(ex);
					} finally {
						doneLatch.countDown();
					}
				});
			}
			assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(unexpectedErrors).isEmpty();
		Medication refreshedMed = medicationRepository.findById(medication.getId()).orElseThrow();
		assertThat(refreshedMed.getRemainingQuantity()).isEqualByComparingTo("90.00");
		// 각 트랜잭션이 99부터 90까지 서로 다른 직렬화 잔여 수량을 관측해야 하며, 이를 통해 Hibernate 1차 캐시 Stale Read가 없음을 확인한다.
		assertThat(observedRemainingQuantities)
				.containsExactlyInAnyOrder("99", "98", "97", "96", "95", "94", "93", "92", "91", "90");
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(fixture.owner().getId()))
				.isEqualTo(threadCount);
	}

	/**
	 * 시나리오 C: 동일 5건 로그 목록을 정순과 역순으로 섞어 20개 스레드가 동시 batch-status 요청할 때
	 * 내부 id ASC 정규화 잠금으로 데드락 없이 1건만 갱신되고 나머지 19건은 멱등 건너뜀 처리되는지 검증한다.
	 */
	@Test
	@DisplayName("시나리오 C: 동일 5건 batch-status를 20스레드(정순/역순 ID 혼합)로 동시 요청 시 updatedCount>0은 정확히 1건, 수량 오차 0.00, 알림 1건이다")
	void concurrentBatchStatusUpdateIsIdempotentAndDeadlockFree() throws Exception {
		TestFixture fixture = createOwnerCaregiverFixture("conc-c");
		Medication med1 = saveMedication(fixture.profile(), "아침약A", new BigDecimal("50.00"));
		Medication med2 = saveMedication(fixture.profile(), "아침약B", new BigDecimal("50.00"));

		List<Long> logIds = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			// 짝수 인덱스는 med1(3건), 홀수 인덱스는 med2(2건)에 배정해 다중 약물 차감 정합성을 함께 검증한다.
			Medication targetMed = (i % 2 == 0) ? med1 : med2;
			IntakeSchedule schedule = saveSchedule(fixture.profile(), targetMed, LocalTime.of(8, i));
			logIds.add(saveLog(schedule, fixture.profile(), targetMed, i).getId());
		}
		// 짝수·홀수 스레드에 정순과 역순 ID 목록을 교차 전달해 서버 정렬 잠금이 누락되면 즉시 AB-BA 데드락이 나도록 유도한다.
		List<Long> reversedLogIds = new ArrayList<>(logIds);
		Collections.reverse(reversedLogIds);

		int threadCount = 20;
		CyclicBarrier barrier = new CyclicBarrier(threadCount);
		CountDownLatch doneLatch = new CountDownLatch(threadCount);
		AtomicInteger updatedResponseCount = new AtomicInteger(0);
		AtomicInteger totalUpdatedItems = new AtomicInteger(0);
		AtomicInteger fullySkippedResponseCount = new AtomicInteger(0);
		List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(threadCount)) {
			for (int i = 0; i < threadCount; i++) {
				List<Long> requestIds = (i % 2 == 0) ? logIds : reversedLogIds;
				executor.submit(() -> {
					try {
						barrier.await(5, TimeUnit.SECONDS);
						IntakeBatchStatusUpdateResponse response = intakeLogService.batchUpdateIntakeStatus(
								fixture.caregiver().getId(),
								fixture.profile().getId(),
								new IntakeBatchStatusUpdateRequest(requestIds, IntakeStatus.TAKEN, null, "일괄 동시 체크")
						);
						if (response.updatedCount() > 0) {
							updatedResponseCount.incrementAndGet();
							totalUpdatedItems.addAndGet(response.updatedCount());
						} else if (response.skippedCount() == 5) {
							fullySkippedResponseCount.incrementAndGet();
						}
					} catch (Throwable ex) {
						unexpectedErrors.add(ex);
					} finally {
						doneLatch.countDown();
					}
				});
			}
			assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(unexpectedErrors).isEmpty();
		assertThat(updatedResponseCount.get()).isEqualTo(1);
		assertThat(totalUpdatedItems.get()).isEqualTo(5);
		assertThat(fullySkippedResponseCount.get()).isEqualTo(threadCount - 1);
		assertThat(medicationRepository.findById(med1.getId()).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("47.00");
		assertThat(medicationRepository.findById(med2.getId()).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("48.00");
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(fixture.owner().getId())).isEqualTo(1L);
		verify(webPushSender, times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
	}

	/**
	 * 시나리오 D: 서로 다른 로그 집합이 (medA, medB)와 (medB, medA) 역순으로 동일 약물을 참조하는 동시 batch-status 요청에서
	 * 2단계 Medication.id ASC 잠금 순서가 교차 데드락을 차단하고 잔여 수량을 정확히 차감하는지 검증한다.
	 */
	@Test
	@DisplayName("시나리오 D: 상이 로그 집합이 서로 역순의 Medication을 참조하는 동시 batch-status 요청에서도 데드락 없이 잔여 수량이 정확히 차감된다")
	void concurrentCrossedMedicationBatchesNeverDeadlock() throws Exception {
		TestFixture fixture = createOwnerCaregiverFixture("conc-d");
		Medication medA = saveMedication(fixture.profile(), "약물A", new BigDecimal("50.00"));
		Medication medB = saveMedication(fixture.profile(), "약물B", new BigDecimal("50.00"));

		// 서로 다른 10개 로그 쌍을 (medA, medB)와 (medB, medA) 역순으로 배치해 2단계 약물 잠금 순서가 어긋나면 데드락이 발생하도록 구성한다.
		int pairCount = 10;
		List<List<Long>> batches = new ArrayList<>(pairCount);
		for (int i = 0; i < pairCount; i++) {
			IntakeSchedule schA = saveSchedule(fixture.profile(), medA, LocalTime.of(9, i));
			IntakeSchedule schB = saveSchedule(fixture.profile(), medB, LocalTime.of(10, i));
			Long logA = saveLog(schA, fixture.profile(), medA, i * 2).getId();
			Long logB = saveLog(schB, fixture.profile(), medB, i * 2 + 1).getId();
			batches.add(i % 2 == 0 ? List.of(logA, logB) : List.of(logB, logA));
		}

		CyclicBarrier barrier = new CyclicBarrier(pairCount);
		CountDownLatch doneLatch = new CountDownLatch(pairCount);
		List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

		try (ExecutorService executor = Executors.newFixedThreadPool(pairCount)) {
			for (int i = 0; i < pairCount; i++) {
				List<Long> batchIds = batches.get(i);
				executor.submit(() -> {
					try {
						barrier.await(5, TimeUnit.SECONDS);
						IntakeBatchStatusUpdateResponse response = intakeLogService.batchUpdateIntakeStatus(
								fixture.caregiver().getId(),
								fixture.profile().getId(),
								new IntakeBatchStatusUpdateRequest(batchIds, IntakeStatus.TAKEN, null, "교차 약물 배치")
						);
						assertThat(response.updatedCount()).isEqualTo(2);
					} catch (Throwable ex) {
						unexpectedErrors.add(ex);
					} finally {
						doneLatch.countDown();
					}
				});
			}
			assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(unexpectedErrors).isEmpty();
		assertThat(medicationRepository.findById(medA.getId()).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("40.00");
		assertThat(medicationRepository.findById(medB.getId()).orElseThrow().getRemainingQuantity())
				.isEqualByComparingTo("40.00");
	}

	private TestFixture createOwnerCaregiverFixture(String prefix) {
		User owner = userRepository.save(User.builder()
				.email(prefix + "-owner@yakieum.com")
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name("소유자")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build());
		User caregiver = userRepository.save(User.builder()
				.email(prefix + "-care@yakieum.com")
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name("보호자")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build());

		pushSubscriptionRepository.save(PushSubscription.builder()
				.user(owner)
				.endpoint("https://fcm.googleapis.com/fcm/send/" + prefix + "-owner")
				.p256dh("p256dh-" + prefix)
				.auth("auth-" + prefix)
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

		return new TestFixture(owner, caregiver, profile);
	}

	private Medication saveMedication(Profile profile, String displayName, BigDecimal remainingQuantity) {
		return medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(remainingQuantity)
				.remainingQuantity(remainingQuantity)
				.active(true)
				.build());
	}

	private IntakeSchedule saveSchedule(Profile profile, Medication medication, LocalTime plannedTime) {
		return intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(profile)
				.medication(medication)
				.scheduleType(ScheduleType.EXACT_TIME)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(plannedTime)
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 12, 4))
				.active(true)
				.build());
	}

	private IntakeLog saveLog(IntakeSchedule schedule, Profile profile, Medication medication, int minuteOffset) {
		return intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(LocalDate.of(2026, 12, 4))
				.scheduledDateTime(OffsetDateTime.parse("2026-12-04T08:00:00+09:00").plusMinutes(minuteOffset))
				.status(IntakeStatus.PENDING)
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

	private record TestFixture(User owner, User caregiver, Profile profile) {
	}
}
