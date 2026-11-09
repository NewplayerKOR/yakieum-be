package com.phillog.domain.medication.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.drug.service.DrugSafetyWarningEvaluator;
import com.phillog.domain.drug.service.DrugService;
import com.phillog.domain.medication.dto.MedicationCreateRequest;
import com.phillog.domain.medication.dto.MedicationResponse;
import com.phillog.domain.medication.dto.MedicationUpdateRequest;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.repository.MedicationRepository;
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
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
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
 * MedicationService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class MedicationServiceTest {

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Mock
	private DrugService drugService;

	@Spy
	private DrugSafetyWarningEvaluator drugSafetyWarningEvaluator = new DrugSafetyWarningEvaluator();

	@InjectMocks
	private MedicationService medicationService;

	@Test
	@DisplayName("식약처 itemSeq 연동 약물 등록 시 DrugCache 참조와 프로필 맞춤형 주의 배지(warnings)가 생성된다")
	void createMedicationWithItemSeqLinksDrugCacheAndEvaluatesWarnings() {
		User owner = createUser(1L, "owner@phillog.com");
		Profile seniorProfile = createProfile(12L, owner, "어머니", LocalDate.of(1952, 3, 10), "아세트아미노펜 알레르기");
		DrugCache drugCache = createDrugCache(101L, "202106092");

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(seniorProfile, ProfileRole.OWNER));
		when(drugService.getOrSyncDrugCacheByItemSeq("202106092")).thenReturn(drugCache);
		when(medicationRepository.save(any(Medication.class))).thenAnswer(invocation -> {
			Medication med = invocation.getArgument(0);
			ReflectionTestUtils.setField(med, "id", 201L);
			return med;
		});

		MedicationCreateRequest request = new MedicationCreateRequest(
				"202106092",
				"해열진통제 (타이레놀 500mg)",
				new BigDecimal("1.00"),
				DosageUnit.TABLET,
				new BigDecimal("30.00"),
				new BigDecimal("30.00"),
				"열이 38도 이상일 때 식후 복용"
		);

		MedicationResponse response = medicationService.createMedication(1L, 12L, request);

		assertThat(response.medicationId()).isEqualTo(201L);
		assertThat(response.profileId()).isEqualTo(12L);
		assertThat(response.drugInfo()).isNotNull();
		assertThat(response.drugInfo().drugCacheId()).isEqualTo(101L);
		assertThat(response.drugInfo().itemSeq()).isEqualTo("202106092");
		assertThat(response.displayName()).isEqualTo("해열진통제 (타이레놀 500mg)");
		assertThat(response.lowStockWarning()).isFalse();
		assertThat(response.active()).isTrue();
		assertThat(response.warnings())
				.extracting(DrugWarningResponse::type)
				.contains(
						DrugSafetyWarningEvaluator.WARNING_TYPE_AGE_CAUTION,
						DrugSafetyWarningEvaluator.WARNING_TYPE_ALLERGY
				);
	}

	@Test
	@DisplayName("itemSeq가 없는 수기 입력 약물/영양제 등록 시 drugInfo는 null이고 warnings는 빈 배열로 반환된다")
	void createManualMedicationWithoutItemSeqSucceeds() {
		User owner = createUser(1L, "owner@phillog.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.save(any(Medication.class))).thenAnswer(invocation -> {
			Medication med = invocation.getArgument(0);
			ReflectionTestUtils.setField(med, "id", 202L);
			return med;
		});

		MedicationCreateRequest request = new MedicationCreateRequest(
				null,
				"오메가3 영양제",
				new BigDecimal("2.00"),
				DosageUnit.CAPSULE,
				new BigDecimal("60.00"),
				new BigDecimal("6.00"),
				"점심 식후 복용"
		);

		MedicationResponse response = medicationService.createMedication(1L, 12L, request);

		assertThat(response.medicationId()).isEqualTo(202L);
		assertThat(response.drugInfo()).isNull();
		assertThat(response.lowStockWarning()).isTrue(); // 6.00 <= 2.00 * 3
		assertThat(response.warnings()).isEmpty();
		verify(drugService, never()).getOrSyncDrugCacheByItemSeq(any());
	}

	@Test
	@DisplayName("프로필별 복용 약물 목록 조회 시 activeOnly 파라미터에 따라 활성 약물 또는 전체 약물을 반환한다")
	void getMedicationsFiltersByActiveOnly() {
		User owner = createUser(1L, "owner@phillog.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1952, 3, 10), null);
		DrugCache drugCache = createDrugCache(101L, "202106092");

		Medication activeMed = Medication.builder()
				.profile(profile)
				.drugCache(drugCache)
				.displayName("타이레놀")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("2.00"))
				.active(true)
				.build();
		ReflectionTestUtils.setField(activeMed, "id", 201L);

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true))
				.thenReturn(List.of(activeMed));

		List<MedicationResponse> responses = medicationService.getMedications(1L, 12L, true);

		assertThat(responses).hasSize(1);
		assertThat(responses.getFirst().medicationId()).isEqualTo(201L);
		assertThat(responses.getFirst().lowStockWarning()).isTrue();
		assertThat(responses.getFirst().warnings()).hasSize(1);
	}

	@Test
	@DisplayName("존재하지 않거나 다른 프로필의 약물을 상세 조회하면 MEDICATION_NOT_FOUND 예외가 발생한다")
	void getMedicationDetailThrowsNotFoundWhenMissing() {
		User owner = createUser(1L, "owner@phillog.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null);

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(999L, 12L))
				.thenReturn(Optional.empty());

		assertThatThrownBy(() -> medicationService.getMedicationDetail(1L, 12L, 999L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.MEDICATION_NOT_FOUND);
	}

	@Test
	@DisplayName("복용 약물 부분 수정 시 잔여 수량, 복용량 등이 갱신되고 lowStockWarning이 재계산된다")
	void updateMedicationUpdatesFieldsAndRecalculatesLowStock() {
		User owner = createUser(1L, "owner@phillog.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null);
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName("비타민C")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(new BigDecimal("2.00"))
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", 205L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(205L, 12L))
				.thenReturn(Optional.of(medication));

		MedicationUpdateRequest updateRequest = new MedicationUpdateRequest(
				"고함량 비타민C 1000mg",
				new BigDecimal("1.00"),
				DosageUnit.TABLET,
				new BigDecimal("60.00"),
				new BigDecimal("60.00"),
				"아침 식후 복용",
				true
		);

		MedicationResponse updated = medicationService.updateMedication(1L, 12L, 205L, updateRequest);

		assertThat(updated.displayName()).isEqualTo("고함량 비타민C 1000mg");
		assertThat(updated.remainingQuantity()).isEqualByComparingTo("60.00");
		assertThat(updated.lowStockWarning()).isFalse();
	}

	@Test
	@DisplayName("복용 약물 비활성화(DELETE) 시 약물과 연결된 모든 IntakeSchedule이 함께 비활성화(Soft Delete)된다")
	void deactivateMedicationSoftDeletesMedicationAndLinkedSchedules() {
		User owner = createUser(1L, "owner@phillog.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1952, 3, 10), null);
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName("혈압약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", 201L);

		IntakeSchedule schedule1 = IntakeSchedule.builder()
				.medication(medication)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build();

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(201L, 12L))
				.thenReturn(Optional.of(medication));
		when(intakeScheduleRepository.findByMedicationId(201L))
				.thenReturn(List.of(schedule1));

		medicationService.deactivateMedication(1L, 12L, 201L);

		assertThat(medication.isActive()).isFalse();
		assertThat(schedule1.isActive()).isFalse();
	}

	private User createUser(Long id, String email) {
		User user = User.builder()
				.email(email)
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private Profile createProfile(
			Long id,
			User owner,
			String name,
			LocalDate birthDate,
			String allergyMemo
	) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.PARENT)
				.birthDate(birthDate)
				.allergyMemo(allergyMemo)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private DrugCache createDrugCache(Long id, String itemSeq) {
		DrugCache cache = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName("타이레놀정500밀리그람(아세트아미노펜)")
				.entpName("(주)한국얀센")
				.efcyQesitm("감기로 인한 발열 및 통증")
				.atpnWarnQesitm("아세트아미노펜 과민증 환자 복용 금지")
				.atpnQesitm("고령자 및 소아는 의사 또는 약사와 상의할 것")
				.intrcQesitm("알코올 병용 주의")
				.itemImageUrl("https://nedrug.mfds.go.kr/itemImage/202106092")
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		ReflectionTestUtils.setField(cache, "id", id);
		return cache;
	}
}
