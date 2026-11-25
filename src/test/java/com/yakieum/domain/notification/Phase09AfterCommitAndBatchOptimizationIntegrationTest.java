package com.yakieum.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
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
import com.yakieum.domain.notification.service.IntakeNotificationBatchService;
import com.yakieum.domain.notification.service.WebPushNotificationService;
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
import com.yakieum.domain.user.dto.UserPasswordChangeRequest;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.domain.user.service.UserService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * TASK-P09-DEV-04 통합 테스트:
 * 1) AFTER_COMMIT 기반 Web Push 발송·인앱 알림 적재(REQUIRES_NEW) 및 Redis Refresh Token 삭제 롤백 격리
 * 2) 만료 구독(410 GONE) Self-Invocation 해소 및 @Modifying 벌크 UPDATE 실제 DB 반영
 * 3) 자정 배치 materializeDailyIntakeLogs N+1 제거(단일 배치 조회 + 다중 타임존)
 * 4) intake_logs.checked_by_user_id 인덱스 생성 확인
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase09AfterCommitAndBatchOptimizationIntegrationTest {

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
	private IntakeLogService intakeLogService;

	@Autowired
	private UserService userService;

	@Autowired
	private IntakeNotificationBatchService intakeNotificationBatchService;

	@Autowired
	private WebPushNotificationService webPushNotificationService;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private TransactionTemplate transactionTemplate;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoBean
	private RefreshTokenRepository refreshTokenRepository;

	@MockitoBean
	private WebPushSender webPushSender;

	@BeforeEach
	void setUp() {
		notificationLogRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();

		reset(refreshTokenRepository, webPushSender, intakeLogRepository);
		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> PushSendResult.success(invocation.getArgument(0), 201));
	}

	@Test
	@DisplayName("트랜잭션 롤백 시 Web Push·인앱 알림 이력이 실행되지 않고, 커밋 시에만 발송 및 REQUIRES_NEW 이력 적재가 수행된다")
	void afterCommitWebPushNotSentOnRollbackAndSentOnCommit() {
		User owner = saveUser("owner-ac@phillog.com", "소유자", "Asia/Seoul");
		User caregiver = saveUser("care-ac@phillog.com", "보호자", "Asia/Seoul");

		pushSubscriptionRepository.save(PushSubscription.builder()
				.user(owner)
				.endpoint("https://fcm.googleapis.com/fcm/send/owner-ac")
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

		Medication medication = saveMedication(profile, "혈압약");
		IntakeSchedule schedule = saveSchedule(profile, medication, LocalTime.of(8, 0));
		IntakeLog log = intakeLogRepository.save(IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(OffsetDateTime.parse("2026-11-19T08:00:00+09:00"))
				.status(IntakeStatus.PENDING)
				.build());

		// 1. 강제 롤백 트랜잭션 내에서 복약 완료 처리 -> DB 롤백 + AFTER_COMMIT 리스너 미실행
		transactionTemplate.executeWithoutResult(status -> {
			intakeLogService.updateIntakeStatus(
					caregiver.getId(),
					profile.getId(),
					log.getId(),
					new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, "롤백 테스트")
			);
			status.setRollbackOnly();
		});

		assertThat(intakeLogRepository.findById(log.getId()).orElseThrow().getStatus())
				.isEqualTo(IntakeStatus.PENDING);
		verify(webPushSender, never()).send(any(), any());
		assertThat(notificationLogRepository.count()).isZero();

		// 2. 정상 커밋 -> DB TAKEN 반영 + AFTER_COMMIT Web Push 발송 + REQUIRES_NEW 인앱 알림 적재
		intakeLogService.updateIntakeStatus(
				caregiver.getId(),
				profile.getId(),
				log.getId(),
				new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, "커밋 테스트")
		);

		assertThat(intakeLogRepository.findById(log.getId()).orElseThrow().getStatus())
				.isEqualTo(IntakeStatus.TAKEN);
		verify(webPushSender, timeout(3000).times(1)).send(any(PushSubscription.class), any(WebPushPayload.class));
		assertThat(notificationLogRepository.countByRecipientUserIdAndReadFalse(owner.getId())).isEqualTo(1L);
	}

	@Test
	@DisplayName("비밀번호 변경 트랜잭션 롤백 시 Redis Refresh Token이 삭제되지 않고, 커밋 시에만 삭제된다")
	void afterCommitRefreshTokenNotDeletedOnRollbackAndDeletedOnCommit() {
		String oldEncoded = passwordEncoder.encode("OldPassword123!");
		User user = userRepository.save(User.builder()
				.email("pw-ac@phillog.com")
				.passwordHash(oldEncoded)
				.name("테스터")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build());

		// 1. 강제 롤백 시 Redis deleteByUserId 미호출
		transactionTemplate.executeWithoutResult(status -> {
			userService.changePassword(
					user.getId(),
					new UserPasswordChangeRequest("OldPassword123!", "NewPassword456!")
			);
			status.setRollbackOnly();
		});

		verify(refreshTokenRepository, never()).deleteByUserId(user.getId());
		assertThat(userRepository.findById(user.getId()).orElseThrow().getPasswordHash()).isEqualTo(oldEncoded);

		// 2. 정상 커밋 시 Redis deleteByUserId 1회 호출
		userService.changePassword(
				user.getId(),
				new UserPasswordChangeRequest("OldPassword123!", "NewPassword456!")
		);

		verify(refreshTokenRepository, times(1)).deleteByUserId(user.getId());
		assertThat(passwordEncoder.matches(
				"NewPassword456!",
				userRepository.findById(user.getId()).orElseThrow().getPasswordHash()
		)).isTrue();
	}

	@Test
	@DisplayName("비동기 발송 중 410 GONE 응답 구독들은 외부 빈 REQUIRES_NEW 벌크 UPDATE로 실제 DB에서 비활성화된다")
	void deactivateExpiredSubscriptionsExecutesBulkUpdateInRealTransaction() {
		User user = saveUser("gone-bulk@phillog.com", "구독회원", "Asia/Seoul");

		PushSubscription activeKeep = pushSubscriptionRepository.save(PushSubscription.builder()
				.user(user)
				.endpoint("https://fcm.googleapis.com/fcm/send/keep")
				.p256dh("p-keep")
				.auth("a-keep")
				.active(true)
				.build());
		PushSubscription goneFirst = pushSubscriptionRepository.save(PushSubscription.builder()
				.user(user)
				.endpoint("https://fcm.googleapis.com/fcm/send/gone-1")
				.p256dh("p-gone-1")
				.auth("a-gone-1")
				.active(true)
				.build());
		PushSubscription goneSecond = pushSubscriptionRepository.save(PushSubscription.builder()
				.user(user)
				.endpoint("https://fcm.googleapis.com/fcm/send/gone-2")
				.p256dh("p-gone-2")
				.auth("a-gone-2")
				.active(true)
				.build());

		when(webPushSender.send(any(PushSubscription.class), any(WebPushPayload.class)))
				.thenAnswer(invocation -> {
					PushSubscription sub = invocation.getArgument(0);
					if (sub.getId().equals(activeKeep.getId())) {
						return PushSendResult.success(sub, 201);
					}
					return PushSendResult.gone(sub, 410);
				});

		WebPushPayload payload = new WebPushPayload(
				"복약 시간 알림",
				"테스트 알림",
				"/profiles/1/intake-logs",
				"bulk-gone-test",
				Map.of("type", "INTAKE_REMINDER", "profileId", 1L)
		);

		List<PushSendResult> results = webPushNotificationService
				.sendToUsersAsync(List.of(user.getId()), payload, OffsetDateTime.parse("2026-11-19T12:00:00+09:00"))
				.join();

		assertThat(results).hasSize(3);
		assertThat(pushSubscriptionRepository.findById(activeKeep.getId()).orElseThrow().isActive()).isTrue();
		assertThat(pushSubscriptionRepository.findById(goneFirst.getId()).orElseThrow().isActive()).isFalse();
		assertThat(pushSubscriptionRepository.findById(goneSecond.getId()).orElseThrow().isActive()).isFalse();
	}

	@Test
	@DisplayName("자정 배치 materializeDailyIntakeLogs는 다중 타임존 환경에서도 N+1 existsBy 호출 없이 단일 배치 조회로 누락분만 생성한다")
	void materializeDailyIntakeLogsEliminatesNPlusOneAndHandlesMultiTimezone() {
		User seoulUser = saveUser("seoul-batch@phillog.com", "서울회원", "Asia/Seoul");
		User nyUser = saveUser("ny-batch@phillog.com", "뉴욕회원", "America/New_York");

		Profile seoulProfile = profileRepository.save(Profile.builder()
				.ownerUser(seoulUser)
				.name("서울본인")
				.relationship(RelationshipType.SELF)
				.build());
		Profile nyProfile = profileRepository.save(Profile.builder()
				.ownerUser(nyUser)
				.name("뉴욕본인")
				.relationship(RelationshipType.SELF)
				.build());

		Medication seoulMed = saveMedication(seoulProfile, "비타민D");
		Medication nyMed = saveMedication(nyProfile, "오메가3");

		IntakeSchedule seoulExistingSchedule = saveSchedule(seoulProfile, seoulMed, LocalTime.of(8, 0));
		IntakeSchedule seoulNewSchedule = saveSchedule(seoulProfile, seoulMed, LocalTime.of(20, 0));
		IntakeSchedule nyNewSchedule = saveSchedule(nyProfile, nyMed, LocalTime.of(9, 0));

		// 2026-11-19 00:05 KST == 2026-11-18 10:05 EST (America/New_York)
		OffsetDateTime midnightKst = OffsetDateTime.parse("2026-11-19T00:05:00+09:00");
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(seoulExistingSchedule)
				.profile(seoulProfile)
				.medication(seoulMed)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(OffsetDateTime.parse("2026-11-19T08:00:00+09:00"))
				.status(IntakeStatus.PENDING)
				.build());

		reset(intakeLogRepository);

		int createdCount = intakeNotificationBatchService.materializeDailyIntakeLogs(midnightKst);

		assertThat(createdCount).isEqualTo(2);
		verify(intakeLogRepository, never()).existsByScheduleIdAndScheduledDate(any(), any());
		verify(intakeLogRepository, times(1)).findExistingScheduleDateKeysByScheduledDateIn(any());

		assertThat(intakeLogRepository.findByScheduleIdAndScheduledDate(
				seoulNewSchedule.getId(), LocalDate.of(2026, 11, 19))).isPresent();
		assertThat(intakeLogRepository.findByScheduleIdAndScheduledDate(
				nyNewSchedule.getId(), LocalDate.of(2026, 11, 18))).isPresent();
	}

	@Test
	@DisplayName("intake_logs 테이블에 회원탈퇴 clearCheckedByUserId 최적화용 idx_intake_logs_checked_by_user_id 인덱스가 생성된다")
	void intakeLogsTableHasCheckedByUserIdIndex() {
		List<String> indexNames = jdbcTemplate.queryForList(
				"""
				SELECT LOWER(INDEX_NAME)
				FROM INFORMATION_SCHEMA.INDEXES
				WHERE LOWER(TABLE_NAME) = 'intake_logs'
				""",
				String.class
		);

		assertThat(indexNames).contains("idx_intake_logs_checked_by_user_id");
	}

	private User saveUser(String email, String name, String timezone) {
		return userRepository.save(User.builder()
				.email(email)
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone(timezone)
				.build());
	}

	private Medication saveMedication(Profile profile, String displayName) {
		return medicationRepository.save(Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("30.00"))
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
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build());
	}
}
