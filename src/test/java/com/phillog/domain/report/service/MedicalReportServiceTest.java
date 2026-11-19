package com.phillog.domain.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.entity.DrugDurCache;
import com.phillog.domain.drug.entity.DurContraindicatedTarget;
import com.phillog.domain.drug.service.DrugSafetyWarningEvaluator;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import com.phillog.domain.intake.entity.PrnIntakeLog;
import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.intake.repository.PrnIntakeLogRepository;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.medication.service.MedicationDepletionCalculator;
import com.phillog.domain.profile.entity.Gender;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.report.dto.MedicalSummaryReportResponse;
import com.phillog.domain.schedule.entity.IntakeSchedule;
import com.phillog.domain.schedule.entity.MealTiming;
import com.phillog.domain.schedule.entity.ScheduleType;
import com.phillog.domain.schedule.entity.TimeSlot;
import com.phillog.domain.schedule.repository.IntakeScheduleRepository;
import com.phillog.domain.symptom.entity.SymptomLog;
import com.phillog.domain.symptom.entity.SymptomSeverity;
import com.phillog.domain.symptom.repository.SymptomLogRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * MedicalReportService 단위 테스트.
 */
class MedicalReportServiceTest {

	private ProfileAccessValidator profileAccessValidator;
	private UserRepository userRepository;
	private MedicationRepository medicationRepository;
	private IntakeScheduleRepository intakeScheduleRepository;
	private IntakeLogRepository intakeLogRepository;
	private PrnIntakeLogRepository prnIntakeLogRepository;
	private SymptomLogRepository symptomLogRepository;
	private DrugService drugService;
	private MedicalReportService medicalReportService;

	private User owner;
	private Profile seniorProfile;

	@BeforeEach
	void setUp() {
		profileAccessValidator = mock(ProfileAccessValidator.class);
		userRepository = mock(UserRepository.class);
		medicationRepository = mock(MedicationRepository.class);
		intakeScheduleRepository = mock(IntakeScheduleRepository.class);
		intakeLogRepository = mock(IntakeLogRepository.class);
		prnIntakeLogRepository = mock(PrnIntakeLogRepository.class);
		symptomLogRepository = mock(SymptomLogRepository.class);
		drugService = mock(DrugService.class);

		medicalReportService = new MedicalReportService(
				profileAccessValidator,
				userRepository,
				medicationRepository,
				intakeScheduleRepository,
				intakeLogRepository,
				prnIntakeLogRepository,
				symptomLogRepository,
				drugService,
				new DrugSafetyWarningEvaluator(),
				new MedicationDepletionCalculator()
		);

		owner = User.builder()
				.email("owner@phillog.com")
				.name("김보호")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(owner, "id", 1L);

		seniorProfile = Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.of(1955, 3, 10))
				.gender(Gender.FEMALE)
				.pregnantOrNursing(false)
				.allergyMemo("페니실린 알레르기")
				.build();
		ReflectionTestUtils.setField(seniorProfile, "id", 12L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(seniorProfile, ProfileRole.OWNER));
	}

	@Test
	@DisplayName("활성 약물·기록이 없는 빈 프로필은 기본 안내 문구와 빈 집계를 반환한다")
	void getMedicalSummaryReturnsEmptyReportForEmptyProfile() {
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true)).thenReturn(List.of());
		when(intakeLogRepository.findAllWithMedicationByProfileIdAndScheduledDateBetween(eq(12L), any(), any()))
				.thenReturn(List.of());
		when(prnIntakeLogRepository.findAllWithDetailsByProfileIdAndTakenAtRange(eq(12L), any(), any()))
				.thenReturn(List.of());
		when(symptomLogRepository.findRecentWithMedicationByProfileIdAndOccurredAtRange(
				eq(12L), any(), any(), any(Pageable.class)))
				.thenReturn(List.of());

		MedicalSummaryReportResponse report = medicalReportService.getMedicalSummary(1L, 12L, 30);

		assertThat(report.days()).isEqualTo(30);
		assertThat(report.patientInfo().profileId()).isEqualTo(12L);
		assertThat(report.patientInfo().age()).isGreaterThanOrEqualTo(70);
		assertThat(report.activeMedications()).isEmpty();
		assertThat(report.durWarnings()).isEmpty();
		assertThat(report.consultationNotice()).isEqualTo(DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE);
		assertThat(report.adherenceSummary().totalCount()).isZero();
		assertThat(report.adherenceSummary().adherenceRate()).isEqualTo(0.0);
		assertThat(report.recentPrnSummary().totalPrnCount()).isZero();
		assertThat(report.recentSymptoms()).isEmpty();
	}

	@Test
	@DisplayName("복합 프로필에서 교차 DUR 경고 중복 제거, 스케줄 요약, PRN 및 이상반응 집계를 정확히 반환한다")
	void getMedicalSummaryAggregatesAndDeduplicatesCrossDurWarnings() {
		DrugCache drugA = DrugCache.builder()
				.itemSeq("ITEM-A")
				.itemName("아스피린프로텍트정")
				.mainIngredient("아스피린")
				.build();
		DrugCache drugB = DrugCache.builder()
				.itemSeq("ITEM-B")
				.itemName("와파린정")
				.mainIngredient("와파린")
				.build();

		DrugDurCache durA = DrugDurCache.builder()
				.itemSeq("ITEM-A")
				.elderlyCautionContent("고령자 출혈 위험")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget("ITEM-B", "와파린정", "INGR-B", "와파린", "출혈 위험 증가", null)
				))
				.build();
		DrugDurCache durB = DrugDurCache.builder()
				.itemSeq("ITEM-B")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget("ITEM-A", "아스피린프로텍트정", "INGR-A", "아스피린", "출혈 위험 증가", null)
				))
				.build();

		Medication medA = Medication.builder()
				.profile(seniorProfile)
				.drugCache(drugA)
				.displayName("혈전약 A")
				.groupName("심혈관")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("20.00"))
				.active(true)
				.build();
		ReflectionTestUtils.setField(medA, "id", 201L);

		Medication medB = Medication.builder()
				.profile(seniorProfile)
				.drugCache(drugB)
				.displayName("항응고제 B")
				.groupName("심혈관")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("15.00"))
				.active(true)
				.build();
		ReflectionTestUtils.setField(medB, "id", 202L);

		Medication prnMed = Medication.builder()
				.profile(seniorProfile)
				.displayName("타이레놀 500mg")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.prn(true)
				.active(true)
				.build();
		ReflectionTestUtils.setField(prnMed, "id", 205L);

		IntakeSchedule scheduleA = IntakeSchedule.builder()
				.profile(seniorProfile)
				.medication(medA)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.now().minusDays(30))
				.active(true)
				.build();
		ReflectionTestUtils.setField(scheduleA, "id", 301L);

		IntakeSchedule scheduleB = IntakeSchedule.builder()
				.profile(seniorProfile)
				.medication(medB)
				.scheduleType(ScheduleType.INTERVAL_HOURS)
				.intervalHours(12)
				.plannedTime(LocalTime.of(9, 0))
				.daysOfWeekMask("MON,WED,FRI")
				.startDate(LocalDate.now().minusDays(30))
				.active(true)
				.build();
		ReflectionTestUtils.setField(scheduleB, "id", 302L);

		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true))
				.thenReturn(List.of(medA, medB, prnMed));
		when(drugService.findDurCacheMapByItemSeqs(any()))
				.thenReturn(Map.of("ITEM-A", durA, "ITEM-B", durB));
		when(intakeScheduleRepository.findByMedicationIdInAndActiveTrue(List.of(201L, 202L, 205L)))
				.thenReturn(List.of(scheduleA, scheduleB));

		IntakeLog logTaken = IntakeLog.builder()
				.profile(seniorProfile).medication(medA).schedule(scheduleA)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.TAKEN).build();
		IntakeLog logMissed = IntakeLog.builder()
				.profile(seniorProfile).medication(medB).schedule(scheduleB)
				.scheduledDate(LocalDate.now())
				.scheduledDateTime(OffsetDateTime.now())
				.status(IntakeStatus.MISSED).build();
		when(intakeLogRepository.findAllWithMedicationByProfileIdAndScheduledDateBetween(eq(12L), any(), any()))
				.thenReturn(List.of(logTaken, logMissed));

		OffsetDateTime prnTime1 = OffsetDateTime.of(2026, 11, 18, 10, 0, 0, 0, ZoneOffset.ofHours(9));
		OffsetDateTime prnTime2 = OffsetDateTime.of(2026, 11, 18, 12, 0, 0, 0, ZoneOffset.ofHours(9));
		PrnIntakeLog prn1 = PrnIntakeLog.builder()
				.profile(seniorProfile).medication(prnMed).takenAt(prnTime2)
				.dosageAmount(BigDecimal.ONE).safetyOverride(true).build();
		PrnIntakeLog prn2 = PrnIntakeLog.builder()
				.profile(seniorProfile).medication(prnMed).takenAt(prnTime1)
				.dosageAmount(BigDecimal.ONE).safetyOverride(false).build();
		when(prnIntakeLogRepository.findAllWithDetailsByProfileIdAndTakenAtRange(eq(12L), any(), any()))
				.thenReturn(List.of(prn1, prn2));

		SymptomLog symptom = SymptomLog.builder()
				.profile(seniorProfile).medication(medA)
				.occurredAt(prnTime2)
				.severity(SymptomSeverity.MILD)
				.symptoms(List.of("속쓰림"))
				.memo("식후 약한 속쓰림")
				.build();
		ReflectionTestUtils.setField(symptom, "id", 5001L);
		when(symptomLogRepository.findRecentWithMedicationByProfileIdAndOccurredAtRange(
				eq(12L), any(), any(), any(Pageable.class)))
				.thenReturn(List.of(symptom));

		MedicalSummaryReportResponse report = medicalReportService.getMedicalSummary(1L, 12L, 30);

		assertThat(report.activeMedications()).hasSize(3);
		assertThat(report.activeMedications().get(0).scheduleSummaries()).containsExactly("아침 식후 30분 (08:30)");
		assertThat(report.activeMedications().get(0).daysRemaining()).isEqualTo(20);
		assertThat(report.activeMedications().get(1).scheduleSummaries()).containsExactly("12시간 간격 (시작 09:00) [월,수,금]");

		// 양방향 병용금기 1건으로 중복 제거 + 고령자 주의 1건 = 총 2건 (DANGER 우선 정렬)
		assertThat(report.durWarnings()).hasSize(2);
		assertThat(report.durWarnings().get(0).severity()).isEqualTo(DrugSafetyWarningEvaluator.SEVERITY_DANGER);
		assertThat(report.durWarnings().get(0).warningType())
				.isEqualTo(DrugSafetyWarningEvaluator.WARNING_TYPE_CONCOMITANT);
		assertThat(report.durWarnings().get(0).relatedMedicationNames())
				.containsExactlyInAnyOrder("혈전약 A", "항응고제 B");
		assertThat(report.durWarnings().get(1).warningType())
				.isEqualTo(DrugSafetyWarningEvaluator.WARNING_TYPE_AGE_CAUTION);
		assertThat(report.consultationNotice()).contains("주의·금기 항목");

		assertThat(report.adherenceSummary().totalCount()).isEqualTo(2);
		assertThat(report.adherenceSummary().takenCount()).isEqualTo(1);
		assertThat(report.adherenceSummary().missedCount()).isEqualTo(1);
		assertThat(report.adherenceSummary().adherenceRate()).isEqualTo(50.0);

		assertThat(report.recentPrnSummary().totalPrnCount()).isEqualTo(2);
		assertThat(report.recentPrnSummary().byMedication()).hasSize(1);
		assertThat(report.recentPrnSummary().byMedication().get(0).doseCount()).isEqualTo(2);
		assertThat(report.recentPrnSummary().byMedication().get(0).safetyOverrideCount()).isEqualTo(1);
		assertThat(report.recentPrnSummary().byMedication().get(0).lastTakenAt()).isEqualTo(prnTime2);

		assertThat(report.recentSymptoms()).hasSize(1);
		assertThat(report.recentSymptoms().get(0).symptomLogId()).isEqualTo(5001L);
		assertThat(report.recentSymptoms().get(0).medicationName()).isEqualTo("혈전약 A");
	}

	@Test
	@DisplayName("days 파라미터가 1~365 범위를 벗어나면 400 COMMON_INVALID_INPUT을 반환한다")
	void getMedicalSummaryRejectsOutOfRangeDays() {
		assertThatThrownBy(() -> medicalReportService.getMedicalSummary(1L, 12L, 0))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		assertThatThrownBy(() -> medicalReportService.getMedicalSummary(1L, 12L, 366))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}
}
