package com.phillog.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.entity.ShareRole;
import com.phillog.domain.profile.entity.ShareStatus;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.schedule.service.ScheduleTimeCalculator;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * IntakeNotificationBatchService 단위 테스트.
 */
class IntakeNotificationBatchServiceTest {

	private IntakeScheduleRepository intakeScheduleRepository;
	private IntakeLogRepository intakeLogRepository;
	private ProfileShareRepository profileShareRepository;
	private ScheduleTimeCalculator scheduleTimeCalculator;
	private WebPushNotificationService webPushNotificationService;
	private IntakeNotificationBatchService batchService;

	@BeforeEach
	void setUp() {
		intakeScheduleRepository = mock(IntakeScheduleRepository.class);
		intakeLogRepository = mock(IntakeLogRepository.class);
		profileShareRepository = mock(ProfileShareRepository.class);
		scheduleTimeCalculator = new ScheduleTimeCalculator();
		webPushNotificationService = mock(WebPushNotificationService.class);
		batchService = new IntakeNotificationBatchService(
				intakeScheduleRepository,
				intakeLogRepository,
				profileShareRepository,
				scheduleTimeCalculator,
				webPushNotificationService
		);
	}

	@Test
	@DisplayName("자정 일괄 선생성 시 당일 요일·기간이 일치하고 미생성된 활성 스케줄만 IntakeLog(PENDING)로 생성한다")
	void materializeDailyIntakeLogsCreatesOnlyMissingScheduledLogs() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication medication = createMedication(20L, profile, "혈압약");

		IntakeSchedule newSchedule = createSchedule(100L, profile, medication, LocalTime.of(8, 0), IntakeSchedule.ALL_DAYS_MASK);
		IntakeSchedule existingSchedule = createSchedule(101L, profile, medication, LocalTime.of(20, 0), IntakeSchedule.ALL_DAYS_MASK);

		OffsetDateTime midnight = OffsetDateTime.parse("2026-11-13T00:00:00+09:00");
		LocalDate targetDate = LocalDate.of(2026, 11, 13);

		when(intakeScheduleRepository.findAllActiveWithProfileAndMedication())
				.thenReturn(List.of(newSchedule, existingSchedule));
		when(intakeLogRepository.existsByScheduleIdAndScheduledDate(100L, targetDate)).thenReturn(false);
		when(intakeLogRepository.existsByScheduleIdAndScheduledDate(101L, targetDate)).thenReturn(true);

		int created = batchService.materializeDailyIntakeLogs(midnight);

		assertThat(created).isEqualTo(1);
		ArgumentCaptor<List<IntakeLog>> captor = ArgumentCaptor.forClass(List.class);
		verify(intakeLogRepository).saveAll(captor.capture());
		assertThat(captor.getValue()).hasSize(1);
		assertThat(captor.getValue().getFirst().getSchedule().getId()).isEqualTo(100L);
		assertThat(captor.getValue().getFirst().getStatus()).isEqualTo(IntakeStatus.PENDING);
	}

	@Test
	@DisplayName("정시 알림 및 Snooze 재알림 도래 시 플래그를 마킹하고 소유자에게 비동기 Web Push를 발송한다")
	void processDueRemindersMarksSentAndDispatchesPush() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		Profile profile = createProfile(10L, owner, "본인", 60);
		Medication medication = createMedication(20L, profile, "비타민D");
		IntakeSchedule schedule = createSchedule(100L, profile, medication, LocalTime.of(8, 0), "1111111");

		OffsetDateTime now = OffsetDateTime.parse("2026-11-13T08:00:00+09:00");

		IntakeLog pendingLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(now.toLocalDate())
				.scheduledDateTime(now)
				.status(IntakeStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(pendingLog, "id", 1001L);

		IntakeLog snoozedLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(now.toLocalDate())
				.scheduledDateTime(now.minusMinutes(10))
				.status(IntakeStatus.SNOOZED)
				.snoozeCount(1)
				.nextSnoozeAt(now)
				.build();
		ReflectionTestUtils.setField(snoozedLog, "id", 1002L);

		when(intakeLogRepository.findPendingDueForReminder(now.minusMinutes(15), now))
				.thenReturn(List.of(pendingLog));
		when(intakeLogRepository.findSnoozedDueForReminder(now))
				.thenReturn(List.of(snoozedLog));

		int sentCount = batchService.processDueReminders(now);

		assertThat(sentCount).isEqualTo(2);
		assertThat(pendingLog.isReminderSent()).isTrue();
		assertThat(snoozedLog.isSnoozeReminderSent()).isTrue();
		verify(webPushNotificationService).sendToUserAsync(eq(1L), argMatchesTitle("복약 시간 알림"));
		verify(webPushNotificationService).sendToUserAsync(eq(1L), argMatchesTitle("다시 알림 - 복약 시간"));
	}

	@Test
	@DisplayName("유예 시간 경과 로그는 MISSED로 전환하고 receiveMissedAlert=true 보호자에게만 케어 알림을 발송한다")
	void processMissedIntakeLogsTransitionsAndNotifiesAlertCaregivers() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User caregiver1 = createUser(2L, "care1@phillog.com", "보호자1");
		User caregiver2 = createUser(3L, "care2@phillog.com", "보호자2");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication medication = createMedication(20L, profile, "혈압약");
		IntakeSchedule schedule = createSchedule(100L, profile, medication, LocalTime.of(8, 0), "1111111");

		OffsetDateTime now = OffsetDateTime.parse("2026-11-13T09:05:00+09:00");

		IntakeLog expiredLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(now.toLocalDate())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-13T08:00:00+09:00"))
				.status(IntakeStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(expiredLog, "id", 1001L);

		IntakeLog withinGraceLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(now.toLocalDate())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-13T08:30:00+09:00"))
				.status(IntakeStatus.SNOOZED)
				.snoozeCount(1)
				.nextSnoozeAt(OffsetDateTime.parse("2026-11-13T08:50:00+09:00"))
				.build();
		ReflectionTestUtils.setField(withinGraceLog, "id", 1002L);

		ProfileShare share1 = ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver1)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();
		ProfileShare share2 = ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver2)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();

		when(intakeLogRepository.findAllByStatusInAndScheduledDateTimeBefore(
				List.of(IntakeStatus.PENDING, IntakeStatus.SNOOZED), now))
				.thenReturn(List.of(expiredLog, withinGraceLog));
		when(profileShareRepository.findAcceptedAlertTargetsByProfileId(10L))
				.thenReturn(List.of(share1, share2));

		int missedCount = batchService.processMissedIntakeLogs(now);

		assertThat(missedCount).isEqualTo(1);
		assertThat(expiredLog.getStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(expiredLog.getNextSnoozeAt()).isNull();
		assertThat(withinGraceLog.getStatus()).isEqualTo(IntakeStatus.SNOOZED);
		verify(webPushNotificationService).sendToUsersAsync(eq(List.of(2L, 3L)), any(WebPushPayload.class));
		verify(webPushNotificationService, never()).sendToUserAsync(any(), any());
	}

	private WebPushPayload argMatchesTitle(String title) {
		return org.mockito.ArgumentMatchers.argThat(payload -> payload != null && title.equals(payload.title()));
	}

	private User createUser(Long id, String email, String name) {
		User user = User.builder()
				.email(email)
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private Profile createProfile(Long id, User owner, String name, int missedThresholdMinutes) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.PARENT)
				.missedThresholdMinutes(missedThresholdMinutes)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private Medication createMedication(Long id, Profile profile, String displayName) {
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", id);
		return medication;
	}

	private IntakeSchedule createSchedule(
			Long id,
			Profile profile,
			Medication medication,
			LocalTime plannedTime,
			String daysMask
	) {
		IntakeSchedule schedule = IntakeSchedule.builder()
				.profile(profile)
				.medication(medication)
				.scheduleType(ScheduleType.EXACT_TIME)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(plannedTime)
				.daysOfWeekMask(daysMask)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule, "id", id);
		return schedule;
	}
}
