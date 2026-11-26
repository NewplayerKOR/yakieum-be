package com.yakieum.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.IntakeLogRepository.PendingMissedDeadlineProjection;
import com.yakieum.domain.intake.repository.IntakeLogRepository.ScheduleDateKey;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.medication.service.MedicationDepletionCalculator;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.event.SchedulerDueCacheInvalidationEvent;
import com.yakieum.domain.notification.event.WebPushDispatchEvent;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * IntakeNotificationBatchService 단위 테스트.
 */
class IntakeNotificationBatchServiceTest {

	private IntakeScheduleRepository intakeScheduleRepository;
	private IntakeLogRepository intakeLogRepository;
	private MedicationRepository medicationRepository;
	private ProfileShareRepository profileShareRepository;
	private ScheduleTimeCalculator scheduleTimeCalculator;
	private MedicationDepletionCalculator medicationDepletionCalculator;
	private ApplicationEventPublisher applicationEventPublisher;
	private IntakeNotificationBatchService batchService;

	@BeforeEach
	void setUp() {
		intakeScheduleRepository = mock(IntakeScheduleRepository.class);
		intakeLogRepository = mock(IntakeLogRepository.class);
		medicationRepository = mock(MedicationRepository.class);
		profileShareRepository = mock(ProfileShareRepository.class);
		scheduleTimeCalculator = new ScheduleTimeCalculator();
		medicationDepletionCalculator = new MedicationDepletionCalculator();
		applicationEventPublisher = mock(ApplicationEventPublisher.class);
		batchService = new IntakeNotificationBatchService(
				intakeScheduleRepository,
				intakeLogRepository,
				medicationRepository,
				profileShareRepository,
				scheduleTimeCalculator,
				medicationDepletionCalculator,
				applicationEventPublisher
		);
	}

	@Test
	@DisplayName("자정 일괄 선생성 시 단일 배치 조회로 기생성 로그를 필터링하고 N+1 existsBy 호출 없이 미생성 스케줄만 생성한다")
	void materializeDailyIntakeLogsCreatesOnlyMissingScheduledLogs() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication medication = createMedication(20L, profile, "혈압약");

		IntakeSchedule newSchedule = createSchedule(100L, profile, medication, LocalTime.of(8, 0), IntakeSchedule.ALL_DAYS_MASK);
		IntakeSchedule existingSchedule = createSchedule(101L, profile, medication, LocalTime.of(20, 0), IntakeSchedule.ALL_DAYS_MASK);

		OffsetDateTime midnight = OffsetDateTime.parse("2026-11-13T00:00:00+09:00");
		LocalDate targetDate = LocalDate.of(2026, 11, 13);

		when(intakeScheduleRepository.findAllActiveWithProfileAndMedication())
				.thenReturn(List.of(newSchedule, existingSchedule));
		when(intakeLogRepository.findExistingScheduleDateKeysByScheduledDateIn(Set.of(targetDate)))
				.thenReturn(List.of(new ScheduleDateKey(101L, targetDate)));

		int created = batchService.materializeDailyIntakeLogs(midnight);

		assertThat(created).isEqualTo(1);
		verify(intakeLogRepository, times(1)).findExistingScheduleDateKeysByScheduledDateIn(Set.of(targetDate));
		verify(intakeLogRepository, never()).existsByScheduleIdAndScheduledDate(any(), any());
		ArgumentCaptor<List<IntakeLog>> captor = ArgumentCaptor.forClass(List.class);
		verify(intakeLogRepository).saveAll(captor.capture());
		assertThat(captor.getValue()).hasSize(1);
		assertThat(captor.getValue().getFirst().getSchedule().getId()).isEqualTo(100L);
		assertThat(captor.getValue().getFirst().getStatus()).isEqualTo(IntakeStatus.PENDING);
	}

	@Test
	@DisplayName("정시 알림 및 Snooze 재알림 도래 시 플래그를 마킹하고 소유자에게 비동기 Web Push를 발송한다")
	void processDueRemindersMarksSentAndDispatchesPush() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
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
		ArgumentCaptor<WebPushDispatchEvent> eventCaptor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher, times(2)).publishEvent(eventCaptor.capture());
		assertThat(eventCaptor.getAllValues()).allSatisfy(event -> {
			assertThat(event.targetUserIds()).containsExactly(1L);
			assertThat(event.referenceTime()).isEqualTo(now);
		});
		assertThat(eventCaptor.getAllValues())
				.extracting(event -> event.payload().title())
				.containsExactly("복약 시간 알림", "다시 알림 - 복약 시간");
	}

	@Test
	@DisplayName("유예 시간 경과 로그는 MISSED로 전환하고 receiveMissedAlert=true 보호자에게만 케어 알림을 발송한다")
	void processMissedIntakeLogsTransitionsAndNotifiesAlertCaregivers() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		User caregiver1 = createUser(2L, "care1@yakieum.com", "보호자1");
		User caregiver2 = createUser(3L, "care2@yakieum.com", "보호자2");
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
		ArgumentCaptor<WebPushDispatchEvent> eventCaptor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher, times(1)).publishEvent(eventCaptor.capture());
		assertThat(eventCaptor.getValue().targetUserIds()).containsExactly(2L, 3L);
		assertThat(eventCaptor.getValue().referenceTime()).isEqualTo(now);
	}

	@Test
	@DisplayName("정시 복약 알림 시 동일 시간·그룹 약물은 묶음 발송하고 미분류 약물은 개별 발송하며 복용 메모는 제외한다")
	void processDueRemindersBundlesSameTimeGroupAndKeepsUncategorizedSingle() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication allergyRep = createMedication(20L, profile, "코싹정", "비염약", "졸음 유발 주의");
		Medication allergyTwo = createMedication(21L, profile, "나조넥스", "비염약", "식전 분무");
		Medication allergyThree = createMedication(22L, profile, "싱귤레어", "비염약", null);
		Medication bpMed = createMedication(23L, profile, "아모잘탄", "혈압약", null);
		Medication ungroupedA = createMedication(24L, profile, "비타민D", null, "오전 식후");
		Medication ungroupedB = createMedication(25L, profile, "유산균", "   ", null);

		OffsetDateTime scheduledKst = OffsetDateTime.parse("2026-11-14T08:00:00+09:00");
		OffsetDateTime scheduledUtcSameInstant = OffsetDateTime.parse("2026-11-13T23:00:00Z");
		OffsetDateTime noon = OffsetDateTime.parse("2026-11-14T12:00:00+09:00");
		OffsetDateTime now = OffsetDateTime.parse("2026-11-14T12:01:00+09:00");

		// logId 역순 입력으로 id 오름차순 대표 선정 검증 + 서로 다른 Offset 표현 동일 Instant 묶음 검증
		IntakeLog g3 = createIntakeLog(1003L, createSchedule(103L, profile, allergyThree, LocalTime.of(8, 0), "1111111"),
				profile, allergyThree, scheduledKst, IntakeStatus.PENDING, 0);
		IntakeLog g1 = createIntakeLog(1001L, createSchedule(101L, profile, allergyRep, LocalTime.of(8, 0), "1111111"),
				profile, allergyRep, scheduledUtcSameInstant, IntakeStatus.PENDING, 0);
		IntakeLog g2 = createIntakeLog(1002L, createSchedule(102L, profile, allergyTwo, LocalTime.of(8, 0), "1111111"),
				profile, allergyTwo, scheduledKst, IntakeStatus.PENDING, 0);
		IntakeLog bpNoonSingle = createIntakeLog(1010L, createSchedule(110L, profile, bpMed, LocalTime.of(12, 0), "1111111"),
				profile, bpMed, noon, IntakeStatus.PENDING, 0);
		IntakeLog u1 = createIntakeLog(2001L, createSchedule(201L, profile, ungroupedA, LocalTime.of(8, 0), "1111111"),
				profile, ungroupedA, scheduledKst, IntakeStatus.PENDING, 0);
		IntakeLog u2 = createIntakeLog(2002L, createSchedule(202L, profile, ungroupedB, LocalTime.of(8, 0), "1111111"),
				profile, ungroupedB, scheduledKst, IntakeStatus.PENDING, 0);

		when(intakeLogRepository.findPendingDueForReminder(now.minusMinutes(15), now))
				.thenReturn(List.of(g3, g1, g2, bpNoonSingle, u1, u2));
		when(intakeLogRepository.findSnoozedDueForReminder(now)).thenReturn(List.of());

		int sentCount = batchService.processDueReminders(now);

		// 묶음 1건(1001..1003) + 그룹 단건 1건(1010) + 미분류 개별 2건(2001, 2002) = 총 4건 발송
		assertThat(sentCount).isEqualTo(4);
		assertThat(g1.isReminderSent()).isTrue();
		assertThat(g2.isReminderSent()).isTrue();
		assertThat(g3.isReminderSent()).isTrue();
		assertThat(bpNoonSingle.isReminderSent()).isTrue();
		assertThat(u1.isReminderSent()).isTrue();
		assertThat(u2.isReminderSent()).isTrue();

		ArgumentCaptor<WebPushDispatchEvent> captor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher, times(4)).publishEvent(captor.capture());
		assertThat(captor.getAllValues()).allSatisfy(event -> {
			assertThat(event.targetUserIds()).containsExactly(1L);
			assertThat(event.referenceTime()).isEqualTo(now);
		});

		List<WebPushPayload> payloads = captor.getAllValues().stream()
				.map(WebPushDispatchEvent::payload)
				.toList();
		assertThat(payloads).extracting(WebPushPayload::body).containsExactly(
				"어머니님의 [비염약 · 코싹정 외 2건] 복용 시간입니다.",
				"어머니님의 [혈압약 · 아모잘탄] 복용 시간입니다.",
				"어머니님의 [비타민D] 복용 시간입니다.",
				"어머니님의 [유산균] 복용 시간입니다."
		);
		assertThat(payloads).allSatisfy(payload -> {
			assertThat(payload.body()).doesNotContain("졸음 유발 주의");
			assertThat(payload.body()).doesNotContain("오전 식후");
		});

		WebPushPayload bundled = payloads.get(0);
		assertThat(bundled.tag()).isEqualTo("intake-reminder-group-1001");
		assertThat(bundled.data()).containsEntry("type", "INTAKE_REMINDER")
				.containsEntry("profileId", 10L)
				.containsEntry("intakeLogId", 1001L)
				.containsEntry("intakeLogIds", List.of(1001L, 1002L, 1003L))
				.containsEntry("count", 3)
				.containsEntry("groupName", "비염약");

		WebPushPayload singleGrouped = payloads.get(1);
		assertThat(singleGrouped.tag()).isEqualTo("intake-reminder-1010");
		assertThat(singleGrouped.data()).containsEntry("count", 1)
				.containsEntry("intakeLogId", 1010L)
				.containsEntry("groupName", "혈압약");

		WebPushPayload uncategorizedFirst = payloads.get(2);
		assertThat(uncategorizedFirst.tag()).isEqualTo("intake-reminder-2001");
		assertThat(uncategorizedFirst.data()).containsEntry("count", 1)
				.containsEntry("intakeLogId", 2001L)
				.containsEntry("groupName", null);
	}

	@Test
	@DisplayName("Snooze 재알림 시 프로필·그룹 단위로 묶어 최대 snoozeCount를 유지하고 모든 로그 플래그를 갱신한다")
	void processDueRemindersBundlesSnoozedByProfileAndGroupWithMaxSnoozeCount() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication med1 = createMedication(20L, profile, "암로디핀", "혈압약", "어지럼 주의");
		Medication med2 = createMedication(21L, profile, "텔미사르탄", "혈압약", null);
		Medication med3 = createMedication(22L, profile, "코싹정", "비염약", null);

		OffsetDateTime morning = OffsetDateTime.parse("2026-11-14T08:00:00+09:00");
		OffsetDateTime lunch = OffsetDateTime.parse("2026-11-14T12:00:00+09:00");
		OffsetDateTime now = OffsetDateTime.parse("2026-11-14T12:15:00+09:00");

		IntakeLog bp2 = createIntakeLog(3002L, createSchedule(302L, profile, med2, LocalTime.of(12, 0), "1111111"),
				profile, med2, lunch, IntakeStatus.SNOOZED, 3);
		IntakeLog bp1 = createIntakeLog(3001L, createSchedule(301L, profile, med1, LocalTime.of(8, 0), "1111111"),
				profile, med1, morning, IntakeStatus.SNOOZED, 1);
		IntakeLog allergySingle = createIntakeLog(3010L, createSchedule(310L, profile, med3, LocalTime.of(12, 0), "1111111"),
				profile, med3, lunch, IntakeStatus.SNOOZED, 2);

		when(intakeLogRepository.findPendingDueForReminder(now.minusMinutes(15), now)).thenReturn(List.of());
		when(intakeLogRepository.findSnoozedDueForReminder(now)).thenReturn(List.of(bp2, bp1, allergySingle));

		int sentCount = batchService.processDueReminders(now);

		assertThat(sentCount).isEqualTo(2);
		assertThat(bp1.isSnoozeReminderSent()).isTrue();
		assertThat(bp2.isSnoozeReminderSent()).isTrue();
		assertThat(allergySingle.isSnoozeReminderSent()).isTrue();

		ArgumentCaptor<WebPushDispatchEvent> captor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher, times(2)).publishEvent(captor.capture());
		assertThat(captor.getAllValues()).allSatisfy(event -> {
			assertThat(event.targetUserIds()).containsExactly(1L);
			assertThat(event.referenceTime()).isEqualTo(now);
		});

		WebPushPayload bpBundled = captor.getAllValues().get(0).payload();
		assertThat(bpBundled.title()).isEqualTo("다시 알림 - 복약 시간");
		assertThat(bpBundled.body()).isEqualTo("어머니님의 [혈압약 · 암로디핀 외 1건] 복용 확인을 잊지 마세요.");
		assertThat(bpBundled.body()).doesNotContain("어지럼 주의");
		assertThat(bpBundled.tag()).isEqualTo("intake-snooze-group-3001-3");
		assertThat(bpBundled.data()).containsEntry("type", "INTAKE_SNOOZE_REMINDER")
				.containsEntry("profileId", 10L)
				.containsEntry("intakeLogId", 3001L)
				.containsEntry("intakeLogIds", List.of(3001L, 3002L))
				.containsEntry("count", 2)
				.containsEntry("groupName", "혈압약")
				.containsEntry("snoozeCount", 3);

		WebPushPayload allergyPayload = captor.getAllValues().get(1).payload();
		assertThat(allergyPayload.body()).isEqualTo("어머니님의 [비염약 · 코싹정] 복용 확인을 잊지 마세요.");
		assertThat(allergyPayload.tag()).isEqualTo("intake-snooze-3010-2");
		assertThat(allergyPayload.data()).containsEntry("snoozeCount", 2).containsEntry("count", 1);
	}

	@Test
	@DisplayName("미복용 케어 알림 시 전체 경과 로그를 MISSED로 전환하고 동시간대·그룹 단위로 묶어 보호자에게 발송한다")
	void processMissedIntakeLogsMarksAllMissedAndBundlesCaregiverAlerts() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		User caregiver = createUser(2L, "care1@yakieum.com", "보호자1");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication med1 = createMedication(20L, profile, "코싹정", "비염약", "식후 30분");
		Medication med2 = createMedication(21L, profile, "나조넥스", "비염약", null);
		Medication ungrouped = createMedication(22L, profile, "비타민D", null, null);

		OffsetDateTime scheduled = OffsetDateTime.parse("2026-11-14T08:00:00+09:00");
		OffsetDateTime now = OffsetDateTime.parse("2026-11-14T09:05:00+09:00");

		IntakeLog l2 = createIntakeLog(1005L, createSchedule(105L, profile, med2, LocalTime.of(8, 0), "1111111"),
				profile, med2, scheduled, IntakeStatus.PENDING, 0);
		IntakeLog l1 = createIntakeLog(1002L, createSchedule(102L, profile, med1, LocalTime.of(8, 0), "1111111"),
				profile, med1, scheduled, IntakeStatus.PENDING, 0);
		IntakeLog u1 = createIntakeLog(2001L, createSchedule(201L, profile, ungrouped, LocalTime.of(8, 0), "1111111"),
				profile, ungrouped, scheduled, IntakeStatus.PENDING, 0);

		when(intakeLogRepository.findAllByStatusInAndScheduledDateTimeBefore(
				List.of(IntakeStatus.PENDING, IntakeStatus.SNOOZED), now))
				.thenReturn(List.of(l2, u1, l1));
		when(profileShareRepository.findAcceptedAlertTargetsByProfileId(10L))
				.thenReturn(List.of(createAlertShare(profile, caregiver)));

		int missedCount = batchService.processMissedIntakeLogs(now);

		assertThat(missedCount).isEqualTo(3);
		assertThat(l1.getStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(l2.getStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(u1.getStatus()).isEqualTo(IntakeStatus.MISSED);

		ArgumentCaptor<WebPushDispatchEvent> captor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher, times(2)).publishEvent(captor.capture());
		assertThat(captor.getAllValues()).allSatisfy(event -> {
			assertThat(event.targetUserIds()).containsExactly(2L);
			assertThat(event.referenceTime()).isEqualTo(now);
		});

		WebPushPayload groupedAlert = captor.getAllValues().get(0).payload();
		assertThat(groupedAlert.title()).isEqualTo("미복용 케어 알림");
		assertThat(groupedAlert.body()).isEqualTo("어머니님이 [비염약 · 코싹정 외 1건] 복용을 아직 완료하지 않았습니다.");
		assertThat(groupedAlert.body()).doesNotContain("식후 30분");
		assertThat(groupedAlert.tag()).isEqualTo("intake-missed-group-1002");
		assertThat(groupedAlert.data()).containsEntry("type", "CAREGIVER_MISSED_ALERT")
				.containsEntry("profileId", 10L)
				.containsEntry("intakeLogId", 1002L)
				.containsEntry("intakeLogIds", List.of(1002L, 1005L))
				.containsEntry("count", 2)
				.containsEntry("groupName", "비염약");

		WebPushPayload singleAlert = captor.getAllValues().get(1).payload();
		assertThat(singleAlert.body()).isEqualTo("어머니님이 [비타민D] 복용을 아직 완료하지 않았습니다.");
		assertThat(singleAlert.tag()).isEqualTo("intake-missed-2001");
		assertThat(singleAlert.data()).containsEntry("count", 1).containsEntry("groupName", null);
	}

	@Test
	@DisplayName("computeNextDueTime은 정시·스누즈·미복용 마감·다음 자정 KST 중 가장 이른 시각을 반환한다")
	void computeNextDueTimeReturnsEarliestAmongAllFourCandidates() {
		OffsetDateTime now = OffsetDateTime.parse("2026-11-26T10:00:00+09:00");
		OffsetDateTime nextMidnight = OffsetDateTime.parse("2026-11-27T00:00:00+09:00");

		// 1. 모든 예정이 없으면 다음 자정 KST 반환
		when(intakeLogRepository.findEarliestPendingReminderTime(now.minusMinutes(15))).thenReturn(null);
		when(intakeLogRepository.findEarliestSnoozeReminderTime()).thenReturn(null);
		when(intakeLogRepository.findPendingMissedDeadlinesBefore(
				List.of(IntakeStatus.PENDING, IntakeStatus.SNOOZED), nextMidnight))
				.thenReturn(List.of());

		assertThat(batchService.computeNextDueTime(now)).isEqualTo(nextMidnight);

		// 2. 정시(12:30), 스누즈(10:20), 미복용 마감(09:00+90m = 10:30) 중 스누즈(10:20)가 최솟값
		OffsetDateTime onTime = OffsetDateTime.parse("2026-11-26T12:30:00+09:00");
		OffsetDateTime snooze = OffsetDateTime.parse("2026-11-26T10:20:00+09:00");
		PendingMissedDeadlineProjection missedCandidate = new PendingMissedDeadlineProjection(
				OffsetDateTime.parse("2026-11-26T09:00:00+09:00"),
				90
		);
		when(intakeLogRepository.findEarliestPendingReminderTime(now.minusMinutes(15))).thenReturn(onTime);
		when(intakeLogRepository.findEarliestSnoozeReminderTime()).thenReturn(snooze);
		when(intakeLogRepository.findPendingMissedDeadlinesBefore(
				List.of(IntakeStatus.PENDING, IntakeStatus.SNOOZED), nextMidnight))
				.thenReturn(List.of(missedCandidate));

		assertThat(batchService.computeNextDueTime(now)).isEqualTo(snooze);

		// 3. 스누즈가 없고 미복용 마감(10:30)이 정시(12:30)보다 빠르면 10:30 반환
		when(intakeLogRepository.findEarliestSnoozeReminderTime()).thenReturn(null);
		assertThat(batchService.computeNextDueTime(now))
				.isEqualTo(OffsetDateTime.parse("2026-11-26T10:30:00+09:00"));
	}

	@Test
	@DisplayName("자정 일일 선생성으로 신규 로그가 생성되면 Smart Gate 캐시 무효화 이벤트를 발행한다")
	void materializeDailyIntakeLogsPublishesCacheInvalidationEvent() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "어머니", 60);
		Medication medication = createMedication(20L, profile, "혈압약");
		IntakeSchedule schedule = createSchedule(100L, profile, medication, LocalTime.of(8, 0), IntakeSchedule.ALL_DAYS_MASK);
		OffsetDateTime midnight = OffsetDateTime.parse("2026-11-26T00:01:00+09:00");

		when(intakeScheduleRepository.findAllActiveWithProfileAndMedication()).thenReturn(List.of(schedule));
		when(intakeLogRepository.findExistingScheduleDateKeysByScheduledDateIn(Set.of(LocalDate.of(2026, 11, 26))))
				.thenReturn(List.of());

		batchService.materializeDailyIntakeLogs(midnight);

		verify(applicationEventPublisher).publishEvent(any(SchedulerDueCacheInvalidationEvent.class));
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
		return createMedication(id, profile, displayName, null, null);
	}

	private Medication createMedication(
			Long id,
			Profile profile,
			String displayName,
			String groupName,
			String instructionsMemo
	) {
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.groupName(groupName)
				.instructionsMemo(instructionsMemo)
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", id);
		return medication;
	}

	private IntakeLog createIntakeLog(
			Long id,
			IntakeSchedule schedule,
			Profile profile,
			Medication medication,
			OffsetDateTime scheduledDateTime,
			IntakeStatus status,
			int snoozeCount
	) {
		IntakeLog intakeLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(medication)
				.scheduledDate(scheduledDateTime.toLocalDate())
				.scheduledDateTime(scheduledDateTime)
				.status(status)
				.snoozeCount(snoozeCount)
				.nextSnoozeAt(status == IntakeStatus.SNOOZED ? scheduledDateTime.plusMinutes(10) : null)
				.build();
		ReflectionTestUtils.setField(intakeLog, "id", id);
		return intakeLog;
	}

	private ProfileShare createAlertShare(Profile profile, User caregiver) {
		return ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();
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
