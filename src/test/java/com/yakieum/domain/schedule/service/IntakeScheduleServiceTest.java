package com.yakieum.domain.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleBatchCreateResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleCreateRequest;
import com.yakieum.domain.schedule.dto.IntakeScheduleResponse;
import com.yakieum.domain.schedule.dto.IntakeScheduleUpdateRequest;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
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

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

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

	@Test
	@DisplayName("스케줄 일괄 등록 시 동일 약물 조회를 재사용하며 전체 저장 및 당일 유효 스케줄 IntakeLog 일괄 보정을 수행한다")
	void createSchedulesBatchSavesAllAndCreatesTodayLogsForScheduledItems() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		Medication med1 = createMedication(201L, profile, "타이레놀", "해열·진통약");
		Medication med2 = createMedication(202L, profile, "비타민D", null);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(201L, 12L))
				.thenReturn(Optional.of(med1));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(202L, 12L))
				.thenReturn(Optional.of(med2));

		AtomicLong idSeq = new AtomicLong(301L);
		when(intakeScheduleRepository.saveAll(anyList())).thenAnswer(invocation -> {
			List<IntakeSchedule> entities = invocation.getArgument(0);
			entities.forEach(entity -> ReflectionTestUtils.setField(entity, "id", idSeq.getAndIncrement()));
			return entities;
		});

		List<String> allDays = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
		IntakeScheduleBatchCreateRequest request = new IntakeScheduleBatchCreateRequest(List.of(
				new IntakeScheduleCreateRequest(
						201L, ScheduleType.TIME_SLOT, TimeSlot.MORNING, MealTiming.AFTER_MEAL,
						null, null, allDays, today.minusDays(1), today.plusDays(7), true
				),
				new IntakeScheduleCreateRequest(
						201L, ScheduleType.TIME_SLOT, TimeSlot.DINNER, MealTiming.AFTER_MEAL,
						null, null, allDays, today.minusDays(1), today.plusDays(7), true
				),
				new IntakeScheduleCreateRequest(
						202L, ScheduleType.EXACT_TIME, null, MealTiming.ANYTIME,
						LocalTime.of(21, 0), null, allDays, today.plusDays(3), today.plusDays(10), false
				)
		));

		IntakeScheduleBatchCreateResponse response = intakeScheduleService.createSchedulesBatch(1L, 12L, request);

		assertThat(response.createdCount()).isEqualTo(3);
		assertThat(response.schedules()).hasSize(3);
		assertThat(response.schedules().get(0).medicationGroupName()).isEqualTo("해열·진통약");
		assertThat(response.schedules().get(0).plannedTime()).isEqualTo(LocalTime.of(8, 0));
		assertThat(response.schedules().get(1).plannedTime()).isEqualTo(LocalTime.of(19, 0));
		assertThat(response.schedules().get(2).medicationGroupName()).isNull();
		verify(medicationRepository, times(1)).findWithDrugCacheByIdAndProfileId(201L, 12L);
		verify(intakeScheduleRepository).saveAll(anyList());

		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<IntakeLog>> logsCaptor = ArgumentCaptor.forClass(List.class);
		verify(intakeLogRepository).saveAll(logsCaptor.capture());
		assertThat(logsCaptor.getValue()).hasSize(2);
	}

	@Test
	@DisplayName("스케줄 일괄 등록 중 1건이라도 약물 미존재 또는 설정 오류이면 저장을 전혀 수행하지 않고 예외를 발생시킨다")
	void createSchedulesBatchFailsAtomicallyWithoutPersistingWhenAnyItemInvalid() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		Medication med1 = createMedication(201L, profile, "타이레놀", "해열·진통약");
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		List<String> allDays = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(201L, 12L))
				.thenReturn(Optional.of(med1));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(999L, 12L))
				.thenReturn(Optional.empty());

		IntakeScheduleBatchCreateRequest missingMedRequest = new IntakeScheduleBatchCreateRequest(List.of(
				new IntakeScheduleCreateRequest(
						201L, ScheduleType.TIME_SLOT, TimeSlot.MORNING, MealTiming.AFTER_MEAL,
						null, null, allDays, today, null, true
				),
				new IntakeScheduleCreateRequest(
						999L, ScheduleType.TIME_SLOT, TimeSlot.DINNER, MealTiming.AFTER_MEAL,
						null, null, allDays, today, null, true
				)
		));

		assertThatThrownBy(() -> intakeScheduleService.createSchedulesBatch(1L, 12L, missingMedRequest))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.MEDICATION_NOT_FOUND);

		IntakeScheduleBatchCreateRequest invalidConfigRequest = new IntakeScheduleBatchCreateRequest(List.of(
				new IntakeScheduleCreateRequest(
						201L, ScheduleType.TIME_SLOT, TimeSlot.MORNING, MealTiming.AFTER_MEAL,
						null, null, allDays, today, null, true
				),
				new IntakeScheduleCreateRequest(
						201L, ScheduleType.EXACT_TIME, null, MealTiming.EMPTY_STOMACH,
						null, null, allDays, today, null, true
				)
		));

		assertThatThrownBy(() -> intakeScheduleService.createSchedulesBatch(1L, 12L, invalidConfigRequest))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SCHEDULE_INVALID_CONFIG);

		verify(intakeScheduleRepository, never()).saveAll(anyList());
		verify(intakeLogRepository, never()).saveAll(anyList());
	}

	@Test
	@DisplayName("스케줄 일괄 등록 시 최대 허용 건수(30건)를 초과하면 COMMON_INVALID_INPUT 예외가 발생한다")
	void createSchedulesBatchRejectsExceedingMaxBatchSize() {
		User owner = createUser(1L);
		Profile profile = createProfile(12L, owner);
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));

		IntakeScheduleCreateRequest sample = new IntakeScheduleCreateRequest(
				201L, ScheduleType.TIME_SLOT, TimeSlot.MORNING, MealTiming.AFTER_MEAL,
				null, null, List.of("MON"), today, null, true
		);
		IntakeScheduleBatchCreateRequest oversizedRequest =
				new IntakeScheduleBatchCreateRequest(Collections.nCopies(31, sample));

		assertThatThrownBy(() -> intakeScheduleService.createSchedulesBatch(1L, 12L, oversizedRequest))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		verify(intakeScheduleRepository, never()).saveAll(anyList());
	}

	private User createUser(Long id) {
		User user = User.builder()
				.email("owner@yakieum.com")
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
