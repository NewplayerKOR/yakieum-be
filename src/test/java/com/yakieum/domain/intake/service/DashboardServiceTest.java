package com.yakieum.domain.intake.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.dto.DashboardProfileSummaryResponse;
import com.yakieum.domain.intake.dto.DashboardTodayResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private ProfileShareRepository profileShareRepository;

	@Mock
	private IntakeLogRepository intakeLogRepository;

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private NotificationLogRepository notificationLogRepository;

	@Mock
	private ScheduleTimeCalculator scheduleTimeCalculator;

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

	@InjectMocks
	private DashboardService dashboardService;

	@Test
	@DisplayName("소유(SELF 우선 → 기타 소유 id 오름차순) 및 공유(profileId 오름차순) 정렬, On-Demand 보정, 집계 및 미읽음 알림 수를 정확히 반환한다")
	void getTodayDashboardAggregatesSortsAndMaterializes() {
		User user = createUser(1L, "user@yakieum.com", "홍길동", "Asia/Seoul");
		User otherOwner = createUser(2L, "other@yakieum.com", "김가족", "Asia/Seoul");

		Profile childOwned = createProfile(5L, user, "자녀", RelationshipType.CHILD);
		Profile selfOwned = createProfile(10L, user, "홍길동", RelationshipType.SELF);
		Profile sharedLaterId = createProfile(20L, otherOwner, "아버지", RelationshipType.PARENT);
		Profile sharedEarlierId = createProfile(12L, otherOwner, "어머니", RelationshipType.PARENT);

		ProfileShare shareLater = ProfileShare.builder()
				.profile(sharedLaterId)
				.sharedUser(user)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.build();
		ProfileShare shareEarlier = ProfileShare.builder()
				.profile(sharedEarlierId)
				.sharedUser(user)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.build();

		LocalDate today = LocalDate.now(KST);

		Medication selfMed = createMedication(101L, selfOwned, "혈압약");
		Medication motherMed = createMedication(102L, sharedEarlierId, "당뇨약");

		IntakeSchedule selfSchedule1 = createSchedule(201L, selfOwned, selfMed, LocalTime.of(8, 0), today);
		IntakeSchedule selfSchedule2 = createSchedule(202L, selfOwned, selfMed, LocalTime.of(12, 0), today);
		IntakeSchedule selfSchedule3 = createSchedule(203L, selfOwned, selfMed, LocalTime.of(19, 30), today);
		IntakeSchedule motherSchedule1 = createSchedule(204L, sharedEarlierId, motherMed, LocalTime.of(9, 0), today);
		IntakeSchedule motherSchedule2 = createSchedule(205L, sharedEarlierId, motherMed, LocalTime.of(13, 0), today);
		IntakeSchedule motherSchedule3 = createSchedule(206L, sharedEarlierId, motherMed, LocalTime.of(18, 0), today);

		OffsetDateTime selfTime1 = ZonedDateTime.of(today, LocalTime.of(8, 0), KST).toOffsetDateTime();
		OffsetDateTime selfTime2 = ZonedDateTime.of(today, LocalTime.of(12, 0), KST).toOffsetDateTime();
		OffsetDateTime selfTime3 = ZonedDateTime.of(today, LocalTime.of(19, 30), KST).toOffsetDateTime();
		OffsetDateTime motherTime1 = ZonedDateTime.of(today, LocalTime.of(9, 0), KST).toOffsetDateTime();
		OffsetDateTime motherTime2 = ZonedDateTime.of(today, LocalTime.of(13, 0), KST).toOffsetDateTime();
		OffsetDateTime motherTime3 = ZonedDateTime.of(today, LocalTime.of(18, 0), KST).toOffsetDateTime();

		IntakeLog selfLog1 = createLog(301L, selfSchedule1, selfOwned, selfMed, today, selfTime1, IntakeStatus.TAKEN);
		IntakeLog selfLog2 = createLog(302L, selfSchedule2, selfOwned, selfMed, today, selfTime2, IntakeStatus.TAKEN);
		// selfSchedule3는 On-Demand로 생성될 누락 스케줄
		IntakeLog motherLog1 = createLog(303L, motherSchedule1, sharedEarlierId, motherMed, today, motherTime1, IntakeStatus.MISSED);
		IntakeLog motherLog2 = createLog(304L, motherSchedule2, sharedEarlierId, motherMed, today, motherTime2, IntakeStatus.SNOOZED);
		IntakeLog motherLog3 = createLog(305L, motherSchedule3, sharedEarlierId, motherMed, today, motherTime3, IntakeStatus.SKIPPED);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(notificationLogRepository.countByRecipientUserIdAndReadFalse(1L)).thenReturn(4L);
		when(profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(1L))
				.thenReturn(List.of(childOwned, selfOwned));
		// ProfileShareRepository가 share.id 순서로 profileId 20 -> 12 역순 반환하는 케이스 시뮬레이션
		when(profileShareRepository.findAllWithProfileBySharedUserIdAndStatus(1L, ShareStatus.ACCEPTED))
				.thenReturn(List.of(shareLater, shareEarlier));

		when(intakeLogRepository.findAllWithProfileAndScheduleByProfileIdInAndScheduledDate(anyCollection(), eq(today)))
				.thenReturn(List.of(selfLog1, selfLog2, motherLog1, motherLog2, motherLog3));

		when(intakeScheduleRepository.findAllActiveWithProfileAndMedicationByProfileIdIn(anyCollection()))
				.thenReturn(List.of(selfSchedule1, selfSchedule2, selfSchedule3, motherSchedule1));
		when(scheduleTimeCalculator.isScheduledOnDate(selfSchedule3, today)).thenReturn(true);
		when(intakeLogRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));

		when(medicationRepository.countLowStockActiveMedicationsByProfileIds(anyCollection()))
				.thenReturn(List.<Object[]>of(new Object[] {12L, 2L}));

		DashboardTodayResponse response = dashboardService.getTodayDashboard(1L, null);

		assertThat(response.date()).isEqualTo(today);
		assertThat(response.totalProfiles()).isEqualTo(4);
		// self(PENDING 1) + mother(SNOOZED 1) = 2
		assertThat(response.totalPendingCount()).isEqualTo(2);
		assertThat(response.totalMissedCount()).isEqualTo(1);
		assertThat(response.unreadNotificationCount()).isEqualTo(4L);

		// 정렬 순서 검증: SELF(10) -> CHILD(5) -> SHARED(12) -> SHARED(20)
		assertThat(response.profiles())
				.extracting(DashboardProfileSummaryResponse::profileId)
				.containsExactly(10L, 5L, 12L, 20L);
		assertThat(response.profiles())
				.extracting(DashboardProfileSummaryResponse::accessRole)
				.containsExactly(ProfileRole.OWNER, ProfileRole.OWNER, ProfileRole.CAREGIVER_EDITOR, ProfileRole.VIEWER);

		DashboardProfileSummaryResponse selfSummary = response.profiles().get(0);
		assertThat(selfSummary.totalCount()).isEqualTo(3);
		assertThat(selfSummary.takenCount()).isEqualTo(2);
		assertThat(selfSummary.pendingCount()).isEqualTo(1);
		assertThat(selfSummary.adherenceRate()).isEqualTo(66.7);
		assertThat(selfSummary.nextPendingTime()).isEqualTo(selfTime3);
		assertThat(selfSummary.lowStockMedicationCount()).isZero();

		DashboardProfileSummaryResponse childSummary = response.profiles().get(1);
		assertThat(childSummary.totalCount()).isZero();
		assertThat(childSummary.adherenceRate()).isEqualTo(0.0);
		assertThat(childSummary.nextPendingTime()).isNull();

		DashboardProfileSummaryResponse motherSummary = response.profiles().get(2);
		assertThat(motherSummary.totalCount()).isEqualTo(3);
		assertThat(motherSummary.snoozedCount()).isEqualTo(1);
		assertThat(motherSummary.missedCount()).isEqualTo(1);
		assertThat(motherSummary.skippedCount()).isEqualTo(1);
		assertThat(motherSummary.adherenceRate()).isEqualTo(0.0);
		assertThat(motherSummary.nextPendingTime()).isEqualTo(motherTime2);
		assertThat(motherSummary.lowStockMedicationCount()).isEqualTo(2);
	}

	@Test
	@DisplayName("과거 일자 조회 시 On-Demand IntakeLog 보정을 수행하지 않는다")
	void pastDateSkipsOnDemandMaterialization() {
		User user = createUser(1L, "user@yakieum.com", "홍길동", "Asia/Seoul");
		Profile selfOwned = createProfile(10L, user, "홍길동", RelationshipType.SELF);
		LocalDate pastDate = LocalDate.now(KST).minusDays(3);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(notificationLogRepository.countByRecipientUserIdAndReadFalse(1L)).thenReturn(0L);
		when(profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(1L)).thenReturn(List.of(selfOwned));
		when(profileShareRepository.findAllWithProfileBySharedUserIdAndStatus(1L, ShareStatus.ACCEPTED))
				.thenReturn(List.of());
		when(intakeLogRepository.findAllWithProfileAndScheduleByProfileIdInAndScheduledDate(List.of(10L), pastDate))
				.thenReturn(List.of());
		when(medicationRepository.countLowStockActiveMedicationsByProfileIds(List.of(10L)))
				.thenReturn(List.of());

		DashboardTodayResponse response = dashboardService.getTodayDashboard(1L, pastDate);

		assertThat(response.date()).isEqualTo(pastDate);
		assertThat(response.totalProfiles()).isEqualTo(1);
		assertThat(response.profiles().getFirst().totalCount()).isZero();
		verify(intakeScheduleRepository, never()).findAllActiveWithProfileAndMedicationByProfileIdIn(anyCollection());
		verify(intakeLogRepository, never()).saveAll(any());
	}

	@Test
	@DisplayName("접근 가능한 프로필이 없으면 빈 목록과 0건 요약을 반환한다")
	void returnsEmptyWhenNoAccessibleProfiles() {
		User user = createUser(1L, "empty@yakieum.com", "신규", "UTC");
		LocalDate utcToday = LocalDate.now(ZoneId.of("UTC"));

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(notificationLogRepository.countByRecipientUserIdAndReadFalse(1L)).thenReturn(3L);
		when(profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(1L)).thenReturn(List.of());
		when(profileShareRepository.findAllWithProfileBySharedUserIdAndStatus(1L, ShareStatus.ACCEPTED))
				.thenReturn(List.of());

		DashboardTodayResponse response = dashboardService.getTodayDashboard(1L, null);

		assertThat(response.date()).isEqualTo(utcToday);
		assertThat(response.totalProfiles()).isZero();
		assertThat(response.totalPendingCount()).isZero();
		assertThat(response.totalMissedCount()).isZero();
		assertThat(response.unreadNotificationCount()).isEqualTo(3L);
		assertThat(response.profiles()).isEmpty();
		verify(intakeLogRepository, never())
				.findAllWithProfileAndScheduleByProfileIdInAndScheduledDate(anyCollection(), any());
	}

	private User createUser(Long id, String email, String name, String timezone) {
		User user = User.builder()
				.email(email)
				.passwordHash("encoded")
				.name(name)
				.timezone(timezone)
				.build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private Profile createProfile(Long id, User owner, String name, RelationshipType relationship) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(relationship)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private Medication createMedication(Long id, Profile profile, String displayName) {
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.build();
		ReflectionTestUtils.setField(medication, "id", id);
		return medication;
	}

	private IntakeSchedule createSchedule(
			Long id,
			Profile profile,
			Medication medication,
			LocalTime plannedTime,
			LocalDate startDate
	) {
		IntakeSchedule schedule = IntakeSchedule.builder()
				.profile(profile)
				.medication(medication)
				.plannedTime(plannedTime)
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(startDate)
				.build();
		ReflectionTestUtils.setField(schedule, "id", id);
		return schedule;
	}

	private IntakeLog createLog(
			Long id,
			IntakeSchedule schedule,
			Profile profile,
			Medication medication,
			LocalDate scheduledDate,
			OffsetDateTime scheduledDateTime,
			IntakeStatus status
	) {
		IntakeLog log = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(scheduledDate)
				.scheduledDateTime(scheduledDateTime)
				.status(status)
				.build();
		ReflectionTestUtils.setField(log, "id", id);
		return log;
	}
}
