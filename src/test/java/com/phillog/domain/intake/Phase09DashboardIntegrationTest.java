package com.phillog.domain.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.notification.entity.NotificationLog;
import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.entity.ShareRole;
import com.phillog.domain.profile.entity.ShareStatus;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.security.JwtTokenProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Phase 09 가족 전체 오늘 복약 대시보드 통합 API(F7: GET /api/v1/dashboard/today) E2E 통합 테스트.
 */
@SpringBootTest
@ActiveProfiles("test")
class Phase09DashboardIntegrationTest {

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

	@Autowired
	private IntakeLogRepository intakeLogRepository;

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private NotificationLogRepository notificationLogRepository;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		mockMvc = MockMvcBuilders.webAppContextSetup(context)
				.apply(springSecurity())
				.build();

		intakeLogRepository.deleteAllInBatch();
		intakeScheduleRepository.deleteAllInBatch();
		medicationRepository.deleteAllInBatch();
		profileShareRepository.deleteAllInBatch();
		profileRepository.deleteAllInBatch();
		pushSubscriptionRepository.deleteAllInBatch();
		notificationLogRepository.deleteAllInBatch();
		userRepository.deleteAllInBatch();
	}

	@Test
	@DisplayName("소유+공유 다중 프로필 정렬, On-Demand 당일 보정, 미수락/회수 제외, 저재고 경계값 및 미읽음 알림 수를 E2E 검증한다")
	void getTodayDashboardFullFlow() throws Exception {
		User caregiver = userRepository.save(User.builder()
				.email("caregiver@phillog.com")
				.passwordHash("encoded")
				.name("홍길동")
				.timezone("Asia/Seoul")
				.build());
		User familyOwner = userRepository.save(User.builder()
				.email("family@phillog.com")
				.passwordHash("encoded")
				.name("김부모")
				.timezone("Asia/Seoul")
				.build());

		// 소유 프로필 2건 (CHILD를 먼저 저장해 ID가 더 작아도 SELF가 최우선 정렬되는지 검증)
		Profile childOwned = profileRepository.save(Profile.builder()
				.ownerUser(caregiver)
				.name("첫째아이")
				.relationship(RelationshipType.CHILD)
				.build());
		Profile selfOwned = profileRepository.save(Profile.builder()
				.ownerUser(caregiver)
				.name("홍길동")
				.relationship(RelationshipType.SELF)
				.build());

		// 공유 프로필 4건: ACCEPTED 2건(VIEWER + CAREGIVER_EDITOR), PENDING 1건, REVOKED 1건
		Profile sharedMother = profileRepository.save(Profile.builder()
				.ownerUser(familyOwner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build());
		Profile sharedFather = profileRepository.save(Profile.builder()
				.ownerUser(familyOwner)
				.name("아버지")
				.relationship(RelationshipType.PARENT)
				.build());
		Profile pendingProfile = profileRepository.save(Profile.builder()
				.ownerUser(familyOwner)
				.name("미수락프로필")
				.relationship(RelationshipType.OTHER)
				.build());
		Profile revokedProfile = profileRepository.save(Profile.builder()
				.ownerUser(familyOwner)
				.name("회수프로필")
				.relationship(RelationshipType.OTHER)
				.build());

		// Father(더 큰 profileId)의 공유를 먼저 저장해도 응답은 profileId 오름차순(Mother -> Father)이어야 함
		profileShareRepository.save(ProfileShare.builder()
				.profile(sharedFather)
				.sharedUser(caregiver)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(sharedMother)
				.sharedUser(caregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(pendingProfile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.PENDING)
				.build());
		profileShareRepository.save(ProfileShare.builder()
				.profile(revokedProfile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.REVOKED)
				.build());

		LocalDate today = LocalDate.now(KST);

		// SELF 약물(정상 재고) & 스케줄 2건 (1건은 TAKEN 기존재, 1건은 On-Demand 자동 보정 대상)
		Medication selfMed = medicationRepository.save(Medication.builder()
				.profile(selfOwned)
				.displayName("비타민D")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(new BigDecimal("10.00"))
				.active(true)
				.build());
		IntakeSchedule selfMorning = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(selfOwned)
				.medication(selfMed)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today.minusDays(5))
				.build());
		intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(selfOwned)
				.medication(selfMed)
				.plannedTime(LocalTime.of(19, 30))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today.minusDays(5))
				.build());
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(selfMorning)
				.profile(selfOwned)
				.medication(selfMed)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(8, 0), KST).toOffsetDateTime())
				.status(IntakeStatus.TAKEN)
				.build());

		// Mother 약물 4건으로 저재고 경계값 검증:
		// 1) 잔여 6.00 / 1회 2.00 (정확히 3회분 -> 저재고 포함)
		Medication motherLowExact = medicationRepository.save(Medication.builder()
				.profile(sharedMother)
				.displayName("혈압약")
				.dosageAmount(new BigDecimal("2.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("6.00"))
				.active(true)
				.build());
		// 2) 잔여 6.01 / 1회 2.00 (3회분 초과 -> 제외)
		medicationRepository.save(Medication.builder()
				.profile(sharedMother)
				.displayName("당뇨약")
				.dosageAmount(new BigDecimal("2.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("6.01"))
				.active(true)
				.build());
		// 3) remainingQuantity == null -> 제외
		medicationRepository.save(Medication.builder()
				.profile(sharedMother)
				.displayName("상비약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(null)
				.active(true)
				.build());
		// 4) active == false + 잔여 1.00 -> 비활성 약물 제외
		medicationRepository.save(Medication.builder()
				.profile(sharedMother)
				.displayName("중단약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("1.00"))
				.active(false)
				.build());

		IntakeSchedule motherMissedSchedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(sharedMother)
				.medication(motherLowExact)
				.plannedTime(LocalTime.of(9, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today.minusDays(5))
				.build());
		IntakeSchedule motherSnoozedSchedule = intakeScheduleRepository.save(IntakeSchedule.builder()
				.profile(sharedMother)
				.medication(motherLowExact)
				.plannedTime(LocalTime.of(13, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today.minusDays(5))
				.build());
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(motherMissedSchedule)
				.profile(sharedMother)
				.medication(motherLowExact)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(9, 0), KST).toOffsetDateTime())
				.status(IntakeStatus.MISSED)
				.build());
		intakeLogRepository.save(IntakeLog.builder()
				.schedule(motherSnoozedSchedule)
				.profile(sharedMother)
				.medication(motherLowExact)
				.scheduledDate(today)
				.scheduledDateTime(ZonedDateTime.of(today, LocalTime.of(13, 0), KST).toOffsetDateTime())
				.status(IntakeStatus.SNOOZED)
				.build());

		// 알림 이력: 본인 미읽음 2건 + 본인 읽음 1건 + 타인 미읽음 1건 => unreadNotificationCount == 2
		notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(caregiver)
				.profileId(selfOwned.getId())
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("알림1")
				.body("본문1")
				.build());
		notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(caregiver)
				.profileId(sharedMother.getId())
				.notificationType(NotificationType.CAREGIVER_MISSED_ALERT)
				.title("알림2")
				.body("본문2")
				.build());
		NotificationLog readLog = NotificationLog.builder()
				.recipientUser(caregiver)
				.profileId(selfOwned.getId())
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("읽은알림")
				.body("본문3")
				.build();
		readLog.markAsRead(OffsetDateTime.now(KST));
		notificationLogRepository.save(readLog);
		notificationLogRepository.save(NotificationLog.builder()
				.recipientUser(familyOwner)
				.profileId(sharedMother.getId())
				.notificationType(NotificationType.INTAKE_REMINDER)
				.title("타인알림")
				.body("본문4")
				.build());

		String accessToken = jwtTokenProvider.createAccessToken(caregiver.getId(), caregiver.getEmail());

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.success").value(true))
				.andExpect(jsonPath("$.message").value("가족 전체 오늘 복약 대시보드를 조회했습니다."))
				.andExpect(jsonPath("$.data.date").value(today.toString()))
				.andExpect(jsonPath("$.data.totalProfiles").value(4))
				.andExpect(jsonPath("$.data.totalPendingCount").value(2))
				.andExpect(jsonPath("$.data.totalMissedCount").value(1))
				.andExpect(jsonPath("$.data.unreadNotificationCount").value(2))
				.andExpect(jsonPath("$.data.profiles.length()").value(4))
				// 정렬 순서: SELF -> CHILD -> Mother(작은 공유 profileId) -> Father(큰 공유 profileId)
				.andExpect(jsonPath("$.data.profiles[0].profileId").value(selfOwned.getId()))
				.andExpect(jsonPath("$.data.profiles[0].accessRole").value("OWNER"))
				.andExpect(jsonPath("$.data.profiles[0].totalCount").value(2))
				.andExpect(jsonPath("$.data.profiles[0].takenCount").value(1))
				.andExpect(jsonPath("$.data.profiles[0].pendingCount").value(1))
				.andExpect(jsonPath("$.data.profiles[0].adherenceRate").value(50.0))
				.andExpect(jsonPath("$.data.profiles[0].lowStockMedicationCount").value(0))
				.andExpect(jsonPath("$.data.profiles[1].profileId").value(childOwned.getId()))
				.andExpect(jsonPath("$.data.profiles[1].accessRole").value("OWNER"))
				.andExpect(jsonPath("$.data.profiles[1].totalCount").value(0))
				.andExpect(jsonPath("$.data.profiles[1].nextPendingTime").doesNotExist())
				.andExpect(jsonPath("$.data.profiles[2].profileId").value(sharedMother.getId()))
				.andExpect(jsonPath("$.data.profiles[2].accessRole").value("CAREGIVER_EDITOR"))
				.andExpect(jsonPath("$.data.profiles[2].totalCount").value(2))
				.andExpect(jsonPath("$.data.profiles[2].snoozedCount").value(1))
				.andExpect(jsonPath("$.data.profiles[2].missedCount").value(1))
				.andExpect(jsonPath("$.data.profiles[2].lowStockMedicationCount").value(1))
				.andExpect(jsonPath("$.data.profiles[3].profileId").value(sharedFather.getId()))
				.andExpect(jsonPath("$.data.profiles[3].accessRole").value("VIEWER"));

		// On-Demand 보정으로 selfOwned의 19:30 스케줄 로그가 1건 생성되었고, 재호출 시 중복 생성되지 않음을 검증
		long countAfterFirstCall = intakeLogRepository.count();
		assertThat(countAfterFirstCall).isEqualTo(4L);

		mockMvc.perform(get("/api/v1/dashboard/today")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.profiles[0].totalCount").value(2));

		assertThat(intakeLogRepository.count()).isEqualTo(countAfterFirstCall);
	}
}
