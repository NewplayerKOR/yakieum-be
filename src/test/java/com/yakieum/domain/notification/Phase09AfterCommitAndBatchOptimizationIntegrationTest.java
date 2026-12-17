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
 * TASK-P09-DEV-04 트랜잭션 경계 격리 및 배치 최적화 회귀 통합 테스트이다.
 *
 * <p>아래 4가지 핵심 불변식이 실제 Spring 트랜잭션 프록시와 DB 스키마 환경에서 동작하는지 검증한다.
 * 1) {@code AFTER_COMMIT} 기반 Web Push 발송·{@code REQUIRES_NEW} 인앱 알림 적재와 Redis Refresh Token 삭제가
 * 롤백 트랜잭션에서 완전히 격리되고 커밋 시에만 실행된다.
 * 2) 만료 구독({@code 410 GONE}) 비활성화가 자기 호출(Self-Invocation) 없이 외부 빈의 {@code REQUIRES_NEW}
 * {@code @Modifying} 벌크 UPDATE로 실제 DB에 반영된다.
 * 3) 자정 배치 {@code materializeDailyIntakeLogs}가 다중 타임존 환경에서도 N+1 {@code existsBy} 호출 없이
 * 단일 배치 조회로 누락분만 생성한다.
 * 4) 회원탈퇴 참조 해제 최적화를 위한 {@code intake_logs.checked_by_user_id} 인덱스가 스키마에 생성되어 있다.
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

	/**
	 * 보호자 대리 복약 완료 시 강제 롤백 트랜잭션에서는 Web Push 발송과 인앱 알림 적재가 실행되지 않고,
	 * 정상 커밋 시에만 AFTER_COMMIT 발송과 REQUIRES_NEW 알림 이력 적재가 수행되는지 검증한다.
	 */
	@Test
	@DisplayName("트랜잭션 롤백 시 Web Push·인앱 알림 이력이 실행되지 않고, 커밋 시에만 발송 및 REQUIRES_NEW 이력 적재가 수행된다")
	void afterCommitWebPushNotSentOnRollbackAndSentOnCommit() {
		User owner = saveUser("owner-ac@yakieum.com", "소유자", "Asia/Seoul");
		User caregiver = saveUser("care-ac@yakieum.com", "보호자", "Asia/Seoul");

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

		// 1. 강제 롤백 트랜잭션에서는 복약 상태가 되돌아가고 AFTER_COMMIT 리스너도 실행되지 않는다.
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

		// 2. 정상 커밋 시에는 DB TAKEN 반영 이후 AFTER_COMMIT Web Push 발송과 REQUIRES_NEW 인앱 알림 적재가 수행된다.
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

	/**
	 * 비밀번호 변경 트랜잭션이 롤백되면 Redis Refresh Token 삭제가 호출되지 않고,
	 * 커밋 시에만 삭제되어 DB와 Redis 간 인증 상태 불일치를 방지하는지 검증한다.
	 */
	@Test
	@DisplayName("비밀번호 변경 트랜잭션 롤백 시 Redis Refresh Token이 삭제되지 않고, 커밋 시에만 삭제된다")
	void afterCommitRefreshTokenNotDeletedOnRollbackAndDeletedOnCommit() {
		String oldEncoded = passwordEncoder.encode("OldPassword123!");
		User user = userRepository.save(User.builder()
				.email("pw-ac@yakieum.com")
				.passwordHash(oldEncoded)
				.name("테스터")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build());

		// 1. 강제 롤백 시에는 Redis Refresh Token 삭제가 호출되지 않고 기존 비밀번호 해시가 유지된다.
		transactionTemplate.executeWithoutResult(status -> {
			userService.changePassword(
					user.getId(),
					new UserPasswordChangeRequest("OldPassword123!", "NewPassword456!")
			);
			status.setRollbackOnly();
		});

		verify(refreshTokenRepository, never()).deleteByUserId(user.getId());
		assertThat(userRepository.findById(user.getId()).orElseThrow().getPasswordHash()).isEqualTo(oldEncoded);

		// 2. 정상 커밋 시에만 Redis Refresh Token 삭제가 1회 호출되고 새 비밀번호 해시가 저장된다.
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

	/**
	 * 비동기 Web Push 발송 중 410 GONE 응답을 받은 만료 구독들이 외부 빈의 REQUIRES_NEW 벌크 UPDATE로
	 * 실제 DB에서 비활성화되고, 정상(201) 응답 구독은 활성 상태를 유지하는지 검증한다.
	 */
	@Test
	@DisplayName("비동기 발송 중 410 GONE 응답 구독들은 외부 빈 REQUIRES_NEW 벌크 UPDATE로 실제 DB에서 비활성화된다")
	void deactivateExpiredSubscriptionsExecutesBulkUpdateInRealTransaction() {
		User user = saveUser("gone-bulk@yakieum.com", "구독회원", "Asia/Seoul");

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

	/**
	 * 자정 배치 materializeDailyIntakeLogs가 서울(KST)과 뉴욕(EST) 다중 타임존 프로필을 각 로컬 일자 기준으로
	 * 처리하면서도, N+1 existsBy 호출 대신 단일 배치 조회로 미생성 로그만 보충하는지 검증한다.
	 */
	@Test
	@DisplayName("자정 배치 materializeDailyIntakeLogs는 다중 타임존 환경에서도 N+1 existsBy 호출 없이 단일 배치 조회로 누락분만 생성한다")
	void materializeDailyIntakeLogsEliminatesNPlusOneAndHandlesMultiTimezone() {
		User seoulUser = saveUser("seoul-batch@yakieum.com", "서울회원", "Asia/Seoul");
		User nyUser = saveUser("ny-batch@yakieum.com", "뉴욕회원", "America/New_York");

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

		// 기준 시각 2026-11-19 00:05 KST는 뉴욕 타임존(America/New_York)에서 2026-11-18 10:05 EST에 해당한다.
		OffsetDateTime midnightKst = OffsetDateTime.parse("2026-11-19T00:05:00+09:00");
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(seoulExistingSchedule)
				.profile(seoulProfile)
				.medication(seoulMed)
				.scheduledDate(LocalDate.of(2026, 11, 19))
				.scheduledDateTime(OffsetDateTime.parse("2026-11-19T08:00:00+09:00"))
				.status(IntakeStatus.PENDING)
				.build());

		// 픽스처 적재 호출 이력을 비워 배치 실행 중 발생하는 리포지토리 쿼리 횟수만 정확히 계측한다.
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

	/**
	 * 회원탈퇴 시 대리 체크 참조 해제(clearCheckedByUserId)의 풀 스캔을 방지하는
	 * idx_intake_logs_checked_by_user_id 인덱스가 실제로 생성되어 있는지 검증한다.
	 */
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
