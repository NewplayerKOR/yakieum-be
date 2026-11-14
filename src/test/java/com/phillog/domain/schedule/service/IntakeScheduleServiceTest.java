package com.phillog.domain.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.phillog.domain.schedule.dto.IntakeScheduleResponse;
import com.phillog.domain.schedule.dto.IntakeScheduleUpdateRequest;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * IntakeScheduleService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class IntakeScheduleServiceTest {

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private IntakeLogRepository intakeLogRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Spy
	private ScheduleTimeCalculator scheduleTimeCalculator = new ScheduleTimeCalculator();

	@InjectMocks
	private IntakeScheduleService intakeScheduleService;

	@Test
	@DisplayName("TIME_SLOT 스케줄 등록 시 plannedTime을 자동 계산하고 당일이 복용일에 해당하면 PENDING IntakeLog를 즉시 생성한다")
	void createScheduleCalculatesPlannedTimeAndCreatesTodayIntakeLog() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		Medication medication = createMedication(201L, profile, "해열진통제 (타이레놀 500mg)", "해열·진통약");
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(201L, 12L))
				.thenReturn(Optional.of(medication));
		when(intakeScheduleRepository.save(any(IntakeSchedule.class))).thenAnswer(invocation -> {
			IntakeSchedule saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 301L);
			return saved;
		});
		when(intakeLogRepository.findByScheduleIdAndScheduledDate(301L, today))
				.thenReturn(Optional.empty());

		IntakeScheduleCreateRequest request = new IntakeScheduleCreateRequest(
				201L,
				ScheduleType.TIME_SLOT,
				TimeSlot.MORNING,
				MealTiming.AFTER_MEAL,
				null,
				null,
				List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"),
				today.minusDays(1),
				today.plusDays(14),
				true
		);

		IntakeScheduleResponse response = intakeScheduleService.createSchedule(1L, 12L, request);

		assertThat(response.scheduleId()).isEqualTo(301L);
		assertThat(response.medicationGroupName()).isEqualTo("해열·진통약");
		assertThat(response.plannedTime()).isEqualTo(LocalTime.of(8, 0)); // 07:30 + 30m
		assertThat(response.daysOfWeek()).containsExactly("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");

		ArgumentCaptor<IntakeLog> logCaptor = ArgumentCaptor.forClass(IntakeLog.class);
		verify(intakeLogRepository).save(logCaptor.capture());
		IntakeLog savedLog = logCaptor.getValue();
		assertThat(savedLog.getStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(savedLog.getScheduledDate()).isEqualTo(today);
		assertThat(savedLog.getScheduledDateTime().toLocalTime()).isEqualTo(LocalTime.of(8, 0));
	}

	@Test
	@DisplayName("프로필별 스케줄 목록 조회 시 activeOnly 및 medicationId 필터가 정상 적용된다")
	void getSchedulesFiltersByMedicationId() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		Medication med1 = createMedication(201L, profile, "타이레놀", "해열·진통약");
		Medication med2 = createMedication(202L, profile, "오메가3", null);

		IntakeSchedule schedule1 = IntakeSchedule.builder()
				.medication(med1)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule1, "id", 301L);

		IntakeSchedule schedule2 = IntakeSchedule.builder()
				.medication(med2)
				.profile(profile)
				.scheduleType(ScheduleType.EXACT_TIME)
				.mealTiming(MealTiming.EMPTY_STOMACH)
				.plannedTime(LocalTime.of(6, 0))
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule2, "id", 302L);

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(intakeScheduleRepository.findAllWithMedicationByProfileIdAndActive(12L, true))
				.thenReturn(List.of(schedule2, schedule1));

		List<IntakeScheduleResponse> filtered = intakeScheduleService.getSchedules(1L, 12L, true, 201L);

		assertThat(filtered).hasSize(1);
		assertThat(filtered.getFirst().scheduleId()).isEqualTo(301L);
		assertThat(filtered.getFirst().medicationDisplayName()).isEqualTo("타이레놀");
		assertThat(filtered.getFirst().medicationGroupName()).isEqualTo("해열·진통약");
	}

	@Test
	@DisplayName("스케줄 수정(PATCH) 시 plannedTime이 변경되면 당일 미체크 PENDING 로그의 scheduledDateTime도 함께 갱신된다")
	void updateScheduleUpdatesTodayPendingLogScheduledDateTime() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		Medication med = createMedication(201L, profile, "혈압약");
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

		IntakeSchedule schedule = IntakeSchedule.builder()
				.medication(med)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(today.minusDays(5))
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule, "id", 301L);

		IntakeLog pendingLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(OffsetDateTime.now().withHour(8).withMinute(0))
				.status(IntakeStatus.PENDING)
				.build();

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(intakeScheduleRepository.findWithMedicationByIdAndProfileId(301L, 12L))
				.thenReturn(Optional.of(schedule));
		when(intakeLogRepository.findByScheduleIdAndScheduledDate(301L, today))
				.thenReturn(Optional.of(pendingLog));

		// 식후(08:00) -> 식전(07:00)으로 수정
		IntakeScheduleUpdateRequest updateRequest = new IntakeScheduleUpdateRequest(
				ScheduleType.TIME_SLOT,
				TimeSlot.MORNING,
				MealTiming.BEFORE_MEAL,
				null,
				null,
				null,
				null,
				null,
				true,
				true
		);

		IntakeScheduleResponse updated = intakeScheduleService.updateSchedule(1L, 12L, 301L, updateRequest);

		assertThat(updated.plannedTime()).isEqualTo(LocalTime.of(7, 0));
		assertThat(pendingLog.getScheduledDateTime().toLocalTime()).isEqualTo(LocalTime.of(7, 0));
	}

	@Test
	@DisplayName("스케줄 비활성화(DELETE) 시 active=false로 전환되고 당일 PENDING 로그는 삭제되며 TAKEN 로그는 보존된다")
	void deactivateScheduleDeletesPendingLogAndPreservesTakenLog() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		Medication med = createMedication(201L, profile, "혈압약");
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

		IntakeSchedule schedule1 = IntakeSchedule.builder()
				.medication(med)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 0))
				.startDate(today.minusDays(1))
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule1, "id", 301L);

		IntakeLog pendingLog = IntakeLog.builder()
				.schedule(schedule1)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.PENDING)
				.build();

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(intakeScheduleRepository.findWithMedicationByIdAndProfileId(301L, 12L))
				.thenReturn(Optional.of(schedule1));
		when(intakeLogRepository.findByScheduleIdAndScheduledDate(301L, today))
				.thenReturn(Optional.of(pendingLog));

		intakeScheduleService.deactivateSchedule(1L, 12L, 301L);

		assertThat(schedule1.isActive()).isFalse();
		verify(intakeLogRepository).delete(pendingLog);

		// 이미 TAKEN 상태인 경우 삭제되지 않는지 검증
		IntakeSchedule schedule2 = IntakeSchedule.builder()
				.medication(med)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.DINNER)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(19, 0))
				.startDate(today.minusDays(1))
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule2, "id", 302L);

		IntakeLog takenLog = IntakeLog.builder()
				.schedule(schedule2)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.TAKEN)
				.build();

		when(intakeScheduleRepository.findWithMedicationByIdAndProfileId(302L, 12L))
				.thenReturn(Optional.of(schedule2));
		when(intakeLogRepository.findByScheduleIdAndScheduledDate(302L, today))
				.thenReturn(Optional.of(takenLog));

		intakeScheduleService.deactivateSchedule(1L, 12L, 302L);

		assertThat(schedule2.isActive()).isFalse();
		verify(intakeLogRepository, never()).delete(takenLog);
	}

	private User createUser(Long id) {
		User user = User.builder()
				.email("owner@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private Profile createProfile(Long id, User owner) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.morningSlotTime(LocalTime.of(7, 30))
				.lunchSlotTime(LocalTime.of(12, 30))
				.dinnerSlotTime(LocalTime.of(18, 30))
				.bedtimeSlotTime(LocalTime.of(22, 30))
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private Medication createMedication(Long id, Profile profile, String displayName) {
		return createMedication(id, profile, displayName, null);
	}

	private Medication createMedication(Long id, Profile profile, String displayName, String groupName) {
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.groupName(groupName)
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", id);
		return medication;
	}
}
