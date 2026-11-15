package com.phillog.domain.intake.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.intake.dto.DailyIntakeChecklistResponse;
import com.phillog.domain.intake.dto.IntakeSnoozeRequest;
import com.phillog.domain.intake.dto.IntakeSnoozeResponse;
import com.phillog.domain.intake.dto.IntakeStatusUpdateRequest;
import com.phillog.domain.intake.dto.IntakeStatusUpdateResponse;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.schedule.service.ScheduleTimeCalculator;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * IntakeLogService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class IntakeLogServiceTest {

	@Mock
	private IntakeLogRepository intakeLogRepository;

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Spy
	private ScheduleTimeCalculator scheduleTimeCalculator = new ScheduleTimeCalculator();

	@InjectMocks
	private IntakeLogService intakeLogService;

	@Test
	@DisplayName("당일 체크리스트 조회 시 미생성 활성 스케줄의 IntakeLog를 On-Demand 보정 생성하고 상태별 요약 카운트를 반환한다")
	void getDailyChecklistMaterializesMissingLogsAndSummarizesCounts() {
		User owner = createUser(1L, "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");
		Medication med = createMedication(201L, profile, "타이레놀", new BigDecimal("1.00"), new BigDecimal("30.00"));
		LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));

		IntakeSchedule morningSchedule = createSchedule(301L, profile, med, TimeSlot.MORNING, LocalTime.of(8, 0), today.minusDays(2));
		IntakeSchedule eveningSchedule = createSchedule(302L, profile, med, TimeSlot.DINNER, LocalTime.of(19, 0), today.minusDays(2));

		IntakeLog morningLog = IntakeLog.builder()
				.schedule(morningSchedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(OffsetDateTime.now().withHour(8).withMinute(0))
				.status(IntakeStatus.TAKEN)
				.actualTakenAt(OffsetDateTime.now().withHour(8).withMinute(5))
				.checkedByUser(owner)
				.note("식후 복용 완료")
				.build();
		ReflectionTestUtils.setField(morningLog, "id", 1001L);

		IntakeLog eveningLog = IntakeLog.builder()
				.schedule(eveningSchedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(today)
				.scheduledDateTime(OffsetDateTime.now().withHour(19).withMinute(0))
				.status(IntakeStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(eveningLog, "id", 1002L);

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(intakeScheduleRepository.findAllWithMedicationByProfileIdAndActive(12L, true))
				.thenReturn(List.of(morningSchedule, eveningSchedule));
		when(intakeLogRepository.existsByScheduleIdAndScheduledDate(301L, today))
				.thenReturn(true);
		when(intakeLogRepository.existsByScheduleIdAndScheduledDate(302L, today))
				.thenReturn(false);
		when(intakeLogRepository.findAllWithDetailsByProfileIdAndScheduledDate(12L, today))
				.thenReturn(List.of(morningLog, eveningLog));

		DailyIntakeChecklistResponse response = intakeLogService.getDailyChecklist(1L, 12L, today);

		verify(intakeLogRepository).save(any(IntakeLog.class)); // 302L에 대해 On-Demand 1건 생성
		assertThat(response.profileId()).isEqualTo(12L);
		assertThat(response.profileName()).isEqualTo("어머니");
		assertThat(response.summary().totalCount()).isEqualTo(2);
		assertThat(response.summary().takenCount()).isEqualTo(1);
		assertThat(response.summary().pendingCount()).isEqualTo(1);
		assertThat(response.logs()).hasSize(2);
		assertThat(response.logs().getFirst().medicationGroupName()).isEqualTo("해열·진통약");
		assertThat(response.logs().getFirst().checkedByUserName()).isEqualTo("홍길동");
	}

	@Test
	@DisplayName("PENDING 상태에서 TAKEN으로 체크 시 실제 복용 시각·체크 회원을 기록하고 약물 잔여 수량을 차감한다")
	void updateIntakeStatusToTakenDeductsRemainingQuantity() {
		User caregiver = createUser(2L, "김보호");
		Profile profile = createProfile(12L, caregiver, "어머니");
		Medication med = createMedication(201L, profile, "혈압약", new BigDecimal("1.00"), new BigDecimal("4.00"));
		IntakeSchedule schedule = createSchedule(301L, profile, med, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());

		IntakeLog log = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(log, "id", 1001L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 2L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.CAREGIVER_EDITOR));
		when(userRepository.findById(2L)).thenReturn(Optional.of(caregiver));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(1001L, 12L))
				.thenReturn(Optional.of(log));

		OffsetDateTime takenTime = OffsetDateTime.parse("2026-11-09T08:05:12+09:00");
		IntakeStatusUpdateRequest request = new IntakeStatusUpdateRequest(
				IntakeStatus.TAKEN,
				takenTime,
				"식후 복용 완료"
		);

		IntakeStatusUpdateResponse response = intakeLogService.updateIntakeStatus(2L, 12L, 1001L, request);

		assertThat(response.previousStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(response.currentStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.checkedByUserId()).isEqualTo(2L);
		assertThat(response.checkedByUserName()).isEqualTo("김보호");
		assertThat(response.medicationRemainingQuantity()).isEqualByComparingTo("3.00");
		assertThat(response.lowStockWarning()).isTrue(); // 3.00 <= 1.00 * 3
	}

	@Test
	@DisplayName("TAKEN 상태에서 PENDING(취소 롤백) 또는 SKIPPED로 전환 시 차감되었던 약물 잔여 수량을 복원한다")
	void rollbackFromTakenRestoresRemainingQuantity() {
		User owner = createUser(1L, "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");
		Medication med = createMedication(201L, profile, "혈압약", new BigDecimal("1.50"), new BigDecimal("28.50"));
		IntakeSchedule schedule = createSchedule(301L, profile, med, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());

		IntakeLog log = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.TAKEN)
				.actualTakenAt(OffsetDateTime.now())
				.checkedByUser(owner)
				.build();
		ReflectionTestUtils.setField(log, "id", 1001L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(1001L, 12L))
				.thenReturn(Optional.of(log));

		IntakeStatusUpdateRequest rollbackRequest = new IntakeStatusUpdateRequest(
				IntakeStatus.PENDING,
				null,
				null
		);

		IntakeStatusUpdateResponse response = intakeLogService.updateIntakeStatus(1L, 12L, 1001L, rollbackRequest);

		assertThat(response.previousStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.currentStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(response.checkedByUserId()).isNull();
		assertThat(response.actualTakenAt()).isNull();
		assertThat(response.medicationRemainingQuantity()).isEqualByComparingTo("30.00");
	}

	@Test
	@DisplayName("동일 상태로의 중복 전이(TAKEN -> TAKEN)나 허용되지 않는 상태(SNOOZED 직접 지정) 요청 시 INTAKE_INVALID_STATUS_TRANSITION 예외가 발생한다")
	void invalidStatusTransitionThrowsException() {
		User owner = createUser(1L, "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");
		Medication med = createMedication(201L, profile, "혈압약", BigDecimal.ONE, new BigDecimal("10.00"));
		IntakeSchedule schedule = createSchedule(301L, profile, med, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());

		IntakeLog takenLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.TAKEN)
				.build();
		ReflectionTestUtils.setField(takenLog, "id", 1001L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(1001L, 12L))
				.thenReturn(Optional.of(takenLog));

		assertThatThrownBy(() -> intakeLogService.updateIntakeStatus(
				1L,
				12L,
				1001L,
				new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, null, null)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);

		verify(intakeLogRepository, never()).save(any());
	}

	@Test
	@DisplayName("다시 알림(Snooze) 요청 시 10분/30분 단위로 최대 3회까지 설정되고 3회 초과 시 INTAKE_SNOOZE_LIMIT_EXCEEDED 예외가 발생한다")
	void snoozeIntakeLogIncrementsCountAndEnforcesMaxLimit() {
		User owner = createUser(1L, "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");
		Medication med = createMedication(201L, profile, "혈압약", BigDecimal.ONE, new BigDecimal("10.00"));
		IntakeSchedule schedule = createSchedule(301L, profile, med, TimeSlot.LUNCH, LocalTime.of(12, 30), LocalDate.now());

		IntakeLog log = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.PENDING)
				.snoozeCount(2)
				.build();
		ReflectionTestUtils.setField(log, "id", 1002L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(1002L, 12L))
				.thenReturn(Optional.of(log));

		// 3번째 Snooze 성공
		IntakeSnoozeResponse snooze3 = intakeLogService.snoozeIntakeLog(
				1L,
				12L,
				1002L,
				new IntakeSnoozeRequest(10)
		);
		assertThat(snooze3.status()).isEqualTo(IntakeStatus.SNOOZED);
		assertThat(snooze3.snoozeCount()).isEqualTo(3);
		assertThat(snooze3.maxSnoozeCount()).isEqualTo(3);
		assertThat(snooze3.nextSnoozeAt()).isNotNull();

		// 4번째 Snooze 시도 -> INTAKE_SNOOZE_LIMIT_EXCEEDED
		assertThatThrownBy(() -> intakeLogService.snoozeIntakeLog(
				1L,
				12L,
				1002L,
				new IntakeSnoozeRequest(30)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.INTAKE_SNOOZE_LIMIT_EXCEEDED);
	}

	@Test
	@DisplayName("오프라인 복약 체크 큐 재전송: MISSED 자동 전환된 로그의 TAKEN/SKIPPED 복구 전이, 과거 actualTakenAt 보존 및 중복 재전송 시 수량 불변을 보장한다")
	void offlineQueueReplayRecoversFromMissedPreservesActualTakenAtAndPreventsDuplicateDeduction() {
		User owner = createUser(1L, "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");
		Medication med = createMedication(201L, profile, "혈압약", new BigDecimal("2.00"), new BigDecimal("10.00"));
		IntakeSchedule morningSchedule = createSchedule(301L, profile, med, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());
		IntakeSchedule eveningSchedule = createSchedule(302L, profile, med, TimeSlot.DINNER, LocalTime.of(18, 30), LocalDate.now());

		IntakeLog missedMorningLog = IntakeLog.builder()
				.schedule(morningSchedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-15T08:00:00+09:00"))
				.status(IntakeStatus.MISSED)
				.build();
		ReflectionTestUtils.setField(missedMorningLog, "id", 1011L);

		IntakeLog missedEveningLog = IntakeLog.builder()
				.schedule(eveningSchedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-15T18:30:00+09:00"))
				.status(IntakeStatus.MISSED)
				.build();
		ReflectionTestUtils.setField(missedEveningLog, "id", 1012L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(1011L, 12L))
				.thenReturn(Optional.of(missedMorningLog));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(1012L, 12L))
				.thenReturn(Optional.of(missedEveningLog));

		// 1. 오프라인 중 MISSED 전환된 아침 로그에 대해 오프라인 탭 시각(08:05:12)을 담아 TAKEN 재전송 -> MISSED -> TAKEN 복구 및 수량 1회 차감(10.00 -> 8.00)
		OffsetDateTime offlineTappedAt = OffsetDateTime.parse("2026-11-15T08:05:12+09:00");
		IntakeStatusUpdateResponse takenReplayResponse = intakeLogService.updateIntakeStatus(
				1L,
				12L,
				1011L,
				new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, offlineTappedAt, "  오프라인 중 식후 복용  ")
		);

		assertThat(takenReplayResponse.previousStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(takenReplayResponse.currentStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(takenReplayResponse.actualTakenAt()).isEqualTo(offlineTappedAt);
		assertThat(takenReplayResponse.medicationRemainingQuantity()).isEqualByComparingTo("8.00");
		assertThat(missedMorningLog.getNote()).isEqualTo("오프라인 중 식후 복용");

		// 2. 타 기기/직전 타임아웃 요청으로 이미 TAKEN 반영된 상태에서 중복 TAKEN 재전송 -> 400 INTAKE_INVALID_STATUS_TRANSITION & 수량 불변(8.00)
		assertThatThrownBy(() -> intakeLogService.updateIntakeStatus(
				1L,
				12L,
				1011L,
				new IntakeStatusUpdateRequest(IntakeStatus.TAKEN, offlineTappedAt, "중복 재전송")
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		assertThat(med.getRemainingQuantity()).isEqualByComparingTo("8.00");
		assertThat(missedMorningLog.getActualTakenAt()).isEqualTo(offlineTappedAt);

		// 3. 오프라인 중 MISSED 전환된 저녁 로그에 대해 SKIPPED 재전송 -> MISSED -> SKIPPED 복구 & 수량 불변(8.00), 중복 SKIPPED 재전송 시 400 차단
		IntakeStatusUpdateResponse skippedReplayResponse = intakeLogService.updateIntakeStatus(
				1L,
				12L,
				1012L,
				new IntakeStatusUpdateRequest(IntakeStatus.SKIPPED, null, "외출로 건너뜀")
		);

		assertThat(skippedReplayResponse.previousStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(skippedReplayResponse.currentStatus()).isEqualTo(IntakeStatus.SKIPPED);
		assertThat(skippedReplayResponse.actualTakenAt()).isNull();
		assertThat(skippedReplayResponse.medicationRemainingQuantity()).isEqualByComparingTo("8.00");

		assertThatThrownBy(() -> intakeLogService.updateIntakeStatus(
				1L,
				12L,
				1012L,
				new IntakeStatusUpdateRequest(IntakeStatus.SKIPPED, null, "중복 건너뜀")
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.INTAKE_INVALID_STATUS_TRANSITION);
		assertThat(med.getRemainingQuantity()).isEqualByComparingTo("8.00");
	}

	private User createUser(Long id, String name) {
		User user = User.builder()
				.email("user" + id + "@phillog.com")
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private Profile createProfile(Long id, User owner, String name) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private Medication createMedication(
			Long id,
			Profile profile,
			String displayName,
			BigDecimal dosageAmount,
			BigDecimal remainingQuantity
	) {
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName(displayName)
				.groupName("해열·진통약")
				.dosageAmount(dosageAmount)
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(remainingQuantity)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", id);
		return medication;
	}

	private IntakeSchedule createSchedule(
			Long id,
			Profile profile,
			Medication medication,
			TimeSlot timeSlot,
			LocalTime plannedTime,
			LocalDate startDate
	) {
		IntakeSchedule schedule = IntakeSchedule.builder()
				.medication(medication)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(timeSlot)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(plannedTime)
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(startDate)
				.active(true)
				.build();
		ReflectionTestUtils.setField(schedule, "id", id);
		return schedule;
	}
}
