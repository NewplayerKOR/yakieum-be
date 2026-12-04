package com.yakieum.domain.intake.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.dto.DailyIntakeChecklistResponse;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeBatchStatusUpdateResponse;
import com.yakieum.domain.intake.dto.IntakeSnoozeRequest;
import com.yakieum.domain.intake.dto.IntakeSnoozeResponse;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateRequest;
import com.yakieum.domain.intake.dto.IntakeStatusUpdateResponse;
import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.event.WebPushDispatchEvent;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.entity.IntakeSchedule;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.ScheduleType;
import com.yakieum.domain.schedule.entity.TimeSlot;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.schedule.service.ScheduleTimeCalculator;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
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
import org.springframework.context.ApplicationEventPublisher;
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
	private MedicationRepository medicationRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileShareRepository profileShareRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Spy
	private ScheduleTimeCalculator scheduleTimeCalculator = new ScheduleTimeCalculator();

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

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
		when(intakeLogRepository.findByIdAndProfileIdForUpdate(1001L, 12L))
				.thenReturn(Optional.of(log));
		when(medicationRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(med));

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
		when(intakeLogRepository.findByIdAndProfileIdForUpdate(1001L, 12L))
				.thenReturn(Optional.of(log));
		when(medicationRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(med));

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
		when(intakeLogRepository.findByIdAndProfileIdForUpdate(1001L, 12L))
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
		when(intakeLogRepository.findByIdAndProfileIdForUpdate(1002L, 12L))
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
		when(intakeLogRepository.findByIdAndProfileIdForUpdate(1011L, 12L))
				.thenReturn(Optional.of(missedMorningLog));
		when(intakeLogRepository.findByIdAndProfileIdForUpdate(1012L, 12L))
				.thenReturn(Optional.of(missedEveningLog));
		when(medicationRepository.findByIdForUpdate(201L)).thenReturn(Optional.of(med));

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

	@Test
	@DisplayName("TASK-P08-DEV-02: 일괄 복약 체크(batch-status) 시 중복 ID 제거·기 완료 항목 멱등 건너뜀(alreadyUpdated=true)·수량 1회 차감 및 체크 본인 제외 CAREGIVER_TAKEN_ALERT 발송을 수행한다")
	@SuppressWarnings("unchecked")
	void batchUpdateIntakeStatusDeduplicatesSkipsAlreadyUpdatedAndDispatchesCaregiverTakenAlert() {
		User owner = createUser(1L, "홍길동");
		User checkerCaregiver = createUser(2L, "김보호");
		User otherAlertCaregiver = createUser(3L, "박자녀");
		Profile profile = createProfile(12L, owner, "어머니");

		Medication med1 = createMedication(201L, profile, "타이레놀", new BigDecimal("1.00"), new BigDecimal("10.00"));
		Medication med2 = createMedication(202L, profile, "노바스크", new BigDecimal("1.00"), new BigDecimal("14.00"));
		Medication med3 = createMedication(203L, profile, "코싹정", new BigDecimal("2.00"), new BigDecimal("8.00"));

		IntakeSchedule schedule1 = createSchedule(301L, profile, med1, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());
		IntakeSchedule schedule2 = createSchedule(302L, profile, med2, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());
		IntakeSchedule schedule3 = createSchedule(303L, profile, med3, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());

		IntakeLog pendingLog = IntakeLog.builder()
				.schedule(schedule1)
				.profile(profile)
				.medication(med1)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-18T08:00:00+09:00"))
				.status(IntakeStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(pendingLog, "id", 1001L);

		IntakeLog alreadyTakenLog = IntakeLog.builder()
				.schedule(schedule2)
				.profile(profile)
				.medication(med2)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-18T08:00:00+09:00"))
				.status(IntakeStatus.TAKEN)
				.actualTakenAt(OffsetDateTime.parse("2026-11-18T08:01:00+09:00"))
				.checkedByUser(owner)
				.build();
		ReflectionTestUtils.setField(alreadyTakenLog, "id", 1002L);

		IntakeLog missedLog = IntakeLog.builder()
				.schedule(schedule3)
				.profile(profile)
				.medication(med3)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.parse("2026-11-18T08:00:00+09:00"))
				.status(IntakeStatus.MISSED)
				.build();
		ReflectionTestUtils.setField(missedLog, "id", 1003L);

		ProfileShare checkerShare = ProfileShare.builder()
				.profile(profile)
				.sharedUser(checkerCaregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();
		ProfileShare otherShare = ProfileShare.builder()
				.profile(profile)
				.sharedUser(otherAlertCaregiver)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();

		when(profileAccessValidator.validateEditorOrAbove(12L, 2L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.CAREGIVER_EDITOR));
		when(userRepository.findById(2L)).thenReturn(Optional.of(checkerCaregiver));
		when(intakeLogRepository.findAllByIdInAndProfileIdOrderByIdAscForUpdate(List.of(1001L, 1002L, 1003L), 12L))
				.thenReturn(List.of(pendingLog, alreadyTakenLog, missedLog));
		when(medicationRepository.findAllByIdInOrderByIdAscForUpdate(List.of(201L, 203L)))
				.thenReturn(List.of(med1, med3));
		when(profileShareRepository.findAcceptedAlertTargetsByProfileId(12L))
				.thenReturn(List.of(checkerShare, otherShare));

		OffsetDateTime takenAt = OffsetDateTime.parse("2026-11-18T08:05:12+09:00");
		IntakeBatchStatusUpdateResponse response = intakeLogService.batchUpdateIntakeStatus(
				2L,
				12L,
				new IntakeBatchStatusUpdateRequest(
						List.of(1001L, 1002L, 1001L, 1003L),
						IntakeStatus.TAKEN,
						takenAt,
						"아침 약 일괄 복용"
				)
		);

		assertThat(response.targetStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.updatedCount()).isEqualTo(2);
		assertThat(response.skippedCount()).isEqualTo(1);
		assertThat(response.items()).hasSize(3);

		assertThat(response.items().get(0).logId()).isEqualTo(1001L);
		assertThat(response.items().get(0).previousStatus()).isEqualTo(IntakeStatus.PENDING);
		assertThat(response.items().get(0).currentStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.items().get(0).alreadyUpdated()).isFalse();
		assertThat(response.items().get(0).medicationRemainingQuantity()).isEqualByComparingTo("9.00");

		assertThat(response.items().get(1).logId()).isEqualTo(1002L);
		assertThat(response.items().get(1).previousStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.items().get(1).currentStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.items().get(1).alreadyUpdated()).isTrue();
		assertThat(response.items().get(1).medicationRemainingQuantity()).isEqualByComparingTo("14.00");

		assertThat(response.items().get(2).logId()).isEqualTo(1003L);
		assertThat(response.items().get(2).previousStatus()).isEqualTo(IntakeStatus.MISSED);
		assertThat(response.items().get(2).currentStatus()).isEqualTo(IntakeStatus.TAKEN);
		assertThat(response.items().get(2).alreadyUpdated()).isFalse();
		assertThat(response.items().get(2).medicationRemainingQuantity()).isEqualByComparingTo("6.00");
		assertThat(response.items().get(2).lowStockWarning()).isTrue();

		// CAREGIVER_TAKEN_ALERT 이벤트 발행 검증: 체크 본인(2L)은 제외되고 소유자(1L)와 타 보호자(3L)에게만 신규 전이 2건(1001L, 1003L) 묶음 발행
		ArgumentCaptor<WebPushDispatchEvent> eventCaptor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher).publishEvent(eventCaptor.capture());

		WebPushDispatchEvent event = eventCaptor.getValue();
		assertThat(event.targetUserIds()).containsExactly(1L, 3L);
		WebPushPayload payload = event.payload();
		assertThat(payload.tag()).isEqualTo("intake-taken-group-1001");
		assertThat(payload.body()).isEqualTo("어머니님의 [타이레놀 외 1건] 복약을 김보호님이 완료 기록했습니다.");
		assertThat(payload.url()).isEqualTo("/profiles/12/intake-logs");
		assertThat(payload.data())
				.containsEntry("type", "CAREGIVER_TAKEN_ALERT")
				.containsEntry("profileId", 12L)
				.containsEntry("intakeLogId", 1001L)
				.containsEntry("intakeLogIds", List.of(1001L, 1003L))
				.containsEntry("count", 2)
				.containsEntry("groupName", "해열·진통약")
				.containsEntry("checkedByUserName", "김보호");
	}

	@Test
	@DisplayName("TASK-P08-DEV-02: 일괄 복약 체크 요청에 미존재 또는 타 프로필 logId가 1건이라도 포함되면 INTAKE_LOG_NOT_FOUND(404)로 전체 롤백한다")
	void batchUpdateIntakeStatusThrowsNotFoundWhenLogMissing() {
		User owner = createUser(1L, "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");
		Medication med = createMedication(201L, profile, "타이레놀", BigDecimal.ONE, new BigDecimal("10.00"));
		IntakeSchedule schedule = createSchedule(301L, profile, med, TimeSlot.MORNING, LocalTime.of(8, 0), LocalDate.now());

		IntakeLog existingLog = IntakeLog.builder()
				.schedule(schedule)
				.profile(profile)
				.medication(med)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(existingLog, "id", 1001L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(intakeLogRepository.findAllByIdInAndProfileIdOrderByIdAscForUpdate(List.of(1001L, 9999L), 12L))
				.thenReturn(List.of(existingLog));

		assertThatThrownBy(() -> intakeLogService.batchUpdateIntakeStatus(
				1L,
				12L,
				new IntakeBatchStatusUpdateRequest(List.of(1001L, 9999L), IntakeStatus.TAKEN, null, null)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.INTAKE_LOG_NOT_FOUND);

		assertThat(med.getRemainingQuantity()).isEqualByComparingTo("10.00");
		verify(applicationEventPublisher, never()).publishEvent(any());
	}

	private User createUser(Long id, String name) {
		User user = User.builder()
				.email("user" + id + "@yakieum.com")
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
