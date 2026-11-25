package com.yakieum.domain.medication.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.entity.DurContraindicatedTarget;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import com.yakieum.domain.drug.service.DrugService;
import com.yakieum.domain.medication.dto.DurConflictItemResponse;
import com.yakieum.domain.medication.dto.MedicationCreateRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckRequest;
import com.yakieum.domain.medication.dto.MedicationDurCheckResponse;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.dto.MedicationUpdateRequest;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.service.ProfileAccessValidator;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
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

	@Spy
	private MedicationDepletionCalculator depletionCalculator = new MedicationDepletionCalculator();

	@InjectMocks
	private MedicationService medicationService;

	@Test
	@DisplayName("식약처 itemSeq 연동 약물 등록 시 DrugCache 참조와 프로필 맞춤형 주의 배지(warnings)가 생성된다")
	void createMedicationWithItemSeqLinksDrugCacheAndEvaluatesWarnings() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile seniorProfile = createProfile(12L, owner, "어머니", LocalDate.of(1952, 3, 10), "아세트아미노펜 알레르기", false);
		DrugCache drugCache = createDrugCache(101L, "202106092", "타이레놀정500밀리그람(아세트아미노펜)", "일반의약품");

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(seniorProfile, ProfileRole.OWNER));
		when(drugService.getOrSyncLightweightDrugByItemSeq("202106092")).thenReturn(drugCache);
		when(medicationRepository.save(any(Medication.class))).thenAnswer(invocation -> {
			Medication med = invocation.getArgument(0);
			ReflectionTestUtils.setField(med, "id", 201L);
			return med;
		});

		MedicationCreateRequest request = new MedicationCreateRequest(
				"202106092",
				"해열진통제 (타이레놀 500mg)",
				"  해열·진통약  ",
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
		assertThat(response.drugInfo().etcOtcName()).isEqualTo("일반의약품");
		assertThat(response.displayName()).isEqualTo("해열진통제 (타이레놀 500mg)");
		assertThat(response.groupName()).isEqualTo("해열·진통약");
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
	@DisplayName("약물 등록 시 프로필 내 기존 활성 복용 약물과의 DUR 병용금기·효능중복 교차 경고를 반환한다")
	void createMedicationEvaluatesCrossWarningsWithExistingActiveMedications() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1985, 5, 20), null, false);
		DrugCache lipitorDrug = createDrugCache(102L, "200001234", "리피토정10밀리그램", "전문의약품");
		DrugCache sporanoxDrug = createDrugCache(103L, "201900123", "스포라녹스캡슐", "전문의약품");

		Medication existingMed = Medication.builder()
				.profile(profile)
				.drugCache(sporanoxDrug)
				.displayName("스포라녹스캡슐")
				.dosageAmount(BigDecimal.ONE)
				.dosageUnit(DosageUnit.CAPSULE)
				.active(true)
				.build();
		ReflectionTestUtils.setField(existingMed, "id", 205L);

		DrugDurCache lipitorDur = DrugDurCache.builder()
				.itemSeq("200001234")
				.efficacyGroupCode("G218")
				.efficacyGroupName("고지혈증치료제")
				.contraindicatedItems(List.of(new DurContraindicatedTarget(
						"201900123", "스포라녹스캡슐", "I001", "이트라코나졸", "횡문근융해증 위험", null
				)))
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(drugService.getOrSyncLightweightDrugByItemSeq("200001234")).thenReturn(lipitorDrug);
		when(medicationRepository.save(any(Medication.class))).thenAnswer(invocation -> {
			Medication med = invocation.getArgument(0);
			ReflectionTestUtils.setField(med, "id", 206L);
			return med;
		});
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true))
				.thenReturn(List.of(existingMed));
		when(drugService.findDurCacheMapByItemSeqs(anyCollection()))
				.thenReturn(Map.of("200001234", lipitorDur));

		MedicationCreateRequest request = new MedicationCreateRequest(
				"200001234", "리피토 10mg", null, BigDecimal.ONE, DosageUnit.TABLET, null, null, null
		);

		MedicationResponse response = medicationService.createMedication(1L, 12L, request);

		assertThat(response.warnings())
				.extracting(DrugWarningResponse::type)
				.contains(DrugSafetyWarningEvaluator.WARNING_TYPE_CONCOMITANT);
		DrugWarningResponse conflict = response.warnings().getFirst();
		assertThat(conflict.conflictingMedicationId()).isEqualTo(205L);
		assertThat(conflict.conflictingItemSeq()).isEqualTo("201900123");
		assertThat(conflict.message()).contains("담당 의사 또는 약사");
	}

	@Test
	@DisplayName("itemSeq가 없는 수기 입력 약물/영양제 등록 시 drugInfo는 null이고 warnings는 빈 배열로 반환된다")
	void createManualMedicationWithoutItemSeqSucceeds() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null, false);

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
				"   ",
				new BigDecimal("2.00"),
				DosageUnit.CAPSULE,
				new BigDecimal("60.00"),
				new BigDecimal("6.00"),
				"점심 식후 복용"
		);

		MedicationResponse response = medicationService.createMedication(1L, 12L, request);

		assertThat(response.medicationId()).isEqualTo(202L);
		assertThat(response.groupName()).isNull();
		assertThat(response.drugInfo()).isNull();
		assertThat(response.lowStockWarning()).isTrue(); // 6.00 <= 2.00 * 3
		assertThat(response.warnings()).isEmpty();
		verify(drugService, never()).getOrSyncLightweightDrugByItemSeq(any());
		verify(drugService, never()).getOrSyncDrugCacheByItemSeq(any());
	}

	@Test
	@DisplayName("프로필별 복용 약물 목록 조회 시 activeOnly=false이면 활성 약물만 교차 검증 피어로 사용하고 DUR 캐시를 1회 배치 조회한다")
	void getMedicationsFiltersByActiveOnlyAndCrossChecksOnce() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1980, 3, 10), null, false);
		DrugCache drugA = createDrugCache(101L, "ITEM_A", "약물A", "전문의약품");
		DrugCache drugB = createDrugCache(102L, "ITEM_B", "약물B", "일반의약품");

		Medication activeMed = Medication.builder()
				.profile(profile).drugCache(drugA).displayName("약물A")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("2.00")).active(true).build();
		ReflectionTestUtils.setField(activeMed, "id", 201L);

		Medication inactiveMed = Medication.builder()
				.profile(profile).drugCache(drugB).displayName("중단약B")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET)
				.remainingQuantity(new BigDecimal("10.00")).active(false).build();
		ReflectionTestUtils.setField(inactiveMed, "id", 202L);

		DrugDurCache durA = DrugDurCache.builder()
				.itemSeq("ITEM_A").efficacyGroupCode("G001").efficacyGroupName("진통제")
				.lastSyncedAt(OffsetDateTime.now()).build();
		DrugDurCache durB = DrugDurCache.builder()
				.itemSeq("ITEM_B").efficacyGroupCode("G001").efficacyGroupName("진통제")
				.lastSyncedAt(OffsetDateTime.now()).build();

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findAllWithDrugCacheByProfileId(12L))
				.thenReturn(List.of(activeMed, inactiveMed));
		when(drugService.findDurCacheMapByItemSeqs(anyCollection()))
				.thenReturn(Map.of("ITEM_A", durA, "ITEM_B", durB));

		List<MedicationResponse> responses = medicationService.getMedications(1L, 12L, false, null);

		assertThat(responses).hasSize(2);
		// 약물A는 비활성 중단약B와 효능군 중복으로 충돌하지 않아야 함
		assertThat(responses.get(0).warnings()).isEmpty();
		// 중단약B는 활성 약물A와의 참조 비교 결과 효능중복이 확인될 수 있으나, 목록 전체 DUR 조회는 1회만 수행
		verify(drugService, times(1)).findDurCacheMapByItemSeqs(anyCollection());
	}

	@Test
	@DisplayName("getMedicationDetail 및 updateMedication 호출 시에도 기존 활성 약물과의 교차 경고를 반영한다")
	void getDetailAndUpdateEvaluateCrossWarnings() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1990, 5, 20), null, false);
		DrugCache drugA = createDrugCache(101L, "ITEM_A", "약물A", "일반의약품");
		DrugCache drugB = createDrugCache(102L, "ITEM_B", "약물B", "일반의약품");

		Medication medA = Medication.builder()
				.profile(profile).drugCache(drugA).displayName("약물A")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET).active(true).build();
		ReflectionTestUtils.setField(medA, "id", 201L);

		Medication medB = Medication.builder()
				.profile(profile).drugCache(drugB).displayName("약물B")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET).active(true).build();
		ReflectionTestUtils.setField(medB, "id", 202L);

		DrugDurCache durA = DrugDurCache.builder()
				.itemSeq("ITEM_A").efficacyGroupCode("NSAID").efficacyGroupName("소염진통제")
				.lastSyncedAt(OffsetDateTime.now()).build();
		DrugDurCache durB = DrugDurCache.builder()
				.itemSeq("ITEM_B").efficacyGroupCode("NSAID").efficacyGroupName("소염진통제")
				.lastSyncedAt(OffsetDateTime.now()).build();

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(201L, 12L))
				.thenReturn(Optional.of(medA));
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true))
				.thenReturn(List.of(medA, medB));
		when(drugService.findDurCacheMapByItemSeqs(anyCollection()))
				.thenReturn(Map.of("ITEM_A", durA, "ITEM_B", durB));

		MedicationResponse detail = medicationService.getMedicationDetail(1L, 12L, 201L);
		assertThat(detail.warnings())
				.extracting(DrugWarningResponse::type)
				.contains(DrugSafetyWarningEvaluator.WARNING_TYPE_EFFICACY_DUPLICATION);

		MedicationResponse updated = medicationService.updateMedication(
				1L, 12L, 201L,
				new MedicationUpdateRequest("약물A 리뉴얼", null, null, null, null, null, null, null)
		);
		assertThat(updated.warnings())
				.extracting(DrugWarningResponse::type)
				.contains(DrugSafetyWarningEvaluator.WARNING_TYPE_EFFICACY_DUPLICATION);
	}

	@Test
	@DisplayName("다건 DUR 사전 체크 시 신규 약물 상호 충돌, 기존 활성 약물 충돌 및 임부금기 DANGER 경고를 일괄 반환한다")
	void checkDurSafetyDetectsIntraCandidateExistingAndPregnancyWarnings() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile pregnantProfile = createProfile(12L, owner, "배우자", LocalDate.of(1992, 4, 1), null, true);

		DrugCache candidate1 = createDrugCache(101L, "200001234", "리피토정10밀리그램", "전문의약품");
		DrugCache candidate2 = createDrugCache(102L, "202106092", "타이레놀정500밀리그람", "일반의약품");
		DrugCache activeDrug = createDrugCache(103L, "201900123", "스포라녹스캡슐", "전문의약품");

		Medication activeMed = Medication.builder()
				.profile(pregnantProfile).drugCache(activeDrug).displayName("스포라녹스캡슐")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.CAPSULE).active(true).build();
		ReflectionTestUtils.setField(activeMed, "id", 205L);

		DrugDurCache dur1 = DrugDurCache.builder()
				.itemSeq("200001234")
				.pregnancyTabooContent("1등급: 태아 기형 위험")
				.efficacyGroupCode("CHOL").efficacyGroupName("고지혈증치료제")
				.contraindicatedItems(List.of(
						new DurContraindicatedTarget("201900123", "스포라녹스캡슐", null, "이트라코나졸", "횡문근융해증", null),
						new DurContraindicatedTarget("202106092", "타이레놀정500밀리그람", null, "아세트아미노펜", "상호 병용 금기 예시", null)
				))
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		DrugDurCache dur2 = DrugDurCache.builder()
				.itemSeq("202106092")
				.efficacyGroupCode("ANALGESIC").efficacyGroupName("해열진통제")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(pregnantProfile, ProfileRole.OWNER));
		Map<String, DrugCache> syncedCandidates = new java.util.LinkedHashMap<>();
		syncedCandidates.put("200001234", candidate1);
		syncedCandidates.put("202106092", candidate2);
		when(drugService.getOrSyncLightweightDrugsByItemSeqs(List.of("200001234", "202106092")))
				.thenReturn(syncedCandidates);
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true))
				.thenReturn(List.of(activeMed));
		when(drugService.findDurCacheMapByItemSeqs(anyCollection()))
				.thenReturn(Map.of("200001234", dur1, "202106092", dur2));

		MedicationDurCheckResponse result = medicationService.checkDurSafety(
				1L, 12L, new MedicationDurCheckRequest(List.of("200001234", "202106092"), null)
		);

		verify(drugService, never()).getOrSyncDrugCacheByItemSeq(any());

		assertThat(result.profileId()).isEqualTo(12L);
		assertThat(result.checkedCount()).isEqualTo(2);
		assertThat(result.activeMedicationCount()).isEqualTo(1);
		assertThat(result.hasDangerWarning()).isTrue();
		assertThat(result.hasWarning()).isTrue();
		assertThat(result.consultationNotice()).contains("담당 의사 또는 약사");
		assertThat(result.conflicts()).hasSize(2);
		assertThat(result.conflicts())
				.extracting(DurConflictItemResponse::existingMedication)
				.containsExactlyInAnyOrder(true, false);
		assertThat(result.items().getFirst().warnings())
				.extracting(DrugWarningResponse::type)
				.contains(
						DrugSafetyWarningEvaluator.WARNING_TYPE_PREGNANCY,
						DrugSafetyWarningEvaluator.WARNING_TYPE_CONCOMITANT
				);
	}

	@Test
	@DisplayName("includeActiveMedications=false 전달 시 기존 활성 약물 조회 없이 요청 목록 내부만 검사한다")
	void checkDurSafetyWithIncludeActiveFalseSkipsActiveMedications() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null, false);
		DrugCache drug1 = createDrugCache(101L, "202106092", "타이레놀정500밀리그람", "일반의약품");

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(drugService.getOrSyncLightweightDrugsByItemSeqs(List.of("202106092")))
				.thenReturn(Map.of("202106092", drug1));

		MedicationDurCheckResponse result = medicationService.checkDurSafety(
				1L, 12L, new MedicationDurCheckRequest(List.of("202106092"), false)
		);

		verify(medicationRepository, never()).findAllWithDrugCacheByProfileIdAndActive(12L, true);
		assertThat(result.checkedCount()).isEqualTo(1);
		assertThat(result.activeMedicationCount()).isZero();
		assertThat(result.hasDangerWarning()).isFalse();
		assertThat(result.hasWarning()).isFalse();
		assertThat(result.consultationNotice()).contains("담당 의사 또는 약사");
		assertThat(result.conflicts()).isEmpty();
	}

	@Test
	@DisplayName("다건 DUR 사전 체크 시 20건 초과/공백이면 400 COMMON_INVALID_INPUT, 미존재 품목이면 404 DRUG_NOT_FOUND 예외를 던진다")
	void checkDurSafetyValidationAndNotFound() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null, false);
		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));

		List<String> overLimit = IntStream.rangeClosed(1, 21).mapToObj(i -> "SEQ" + i).toList();
		assertThatThrownBy(() -> medicationService.checkDurSafety(
				1L, 12L, new MedicationDurCheckRequest(overLimit, true)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		when(drugService.getOrSyncLightweightDrugsByItemSeqs(List.of("MISSING")))
				.thenThrow(new BusinessException(ErrorCode.DRUG_NOT_FOUND));
		assertThatThrownBy(() -> medicationService.checkDurSafety(
				1L, 12L, new MedicationDurCheckRequest(List.of("MISSING"), true)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.DRUG_NOT_FOUND);
	}

	@Test
	@DisplayName("존재하지 않거나 다른 프로필의 약물을 상세 조회하면 MEDICATION_NOT_FOUND 예외가 발생한다")
	void getMedicationDetailThrowsNotFoundWhenMissing() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null, false);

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
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "나", LocalDate.of(1995, 5, 20), null, false);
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
				null,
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
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1952, 3, 10), null, false);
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

	@Test
	@DisplayName("groupName 목록 필터(?groupName= 및 빈 문자열 미분류) 적용 시에도 DUR 교차 경고는 필터링되지 않은 전체 활성 약물 기준으로 평가한다")
	void getMedicationsFiltersByGroupNameWhilePreservingFullActiveDurCrossWarnings() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1985, 5, 20), null, false);
		DrugCache drugRhinitis = createDrugCache(101L, "ITEM_RHINITIS", "코싹정", "일반의약품");
		DrugCache drugOther = createDrugCache(102L, "ITEM_OTHER", "충돌약물", "전문의약품");

		Medication rhinitisMed = Medication.builder()
				.profile(profile).drugCache(drugRhinitis).displayName("코싹정").groupName("비염약")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET).active(true).build();
		ReflectionTestUtils.setField(rhinitisMed, "id", 201L);

		Medication ungroupedConflictMed = Medication.builder()
				.profile(profile).drugCache(drugOther).displayName("미분류 충돌약")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET).active(true).build();
		ReflectionTestUtils.setField(ungroupedConflictMed, "id", 202L);

		DrugDurCache durRhinitis = DrugDurCache.builder()
				.itemSeq("ITEM_RHINITIS")
				.contraindicatedItems(List.of(new DurContraindicatedTarget(
						"ITEM_OTHER", "충돌약물", "ING01", "충돌성분", "병용 금기 사유", null
				)))
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		DrugDurCache durOther = DrugDurCache.builder()
				.itemSeq("ITEM_OTHER")
				.lastSyncedAt(OffsetDateTime.now())
				.build();

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findAllWithDrugCacheByProfileIdAndActive(12L, true))
				.thenReturn(List.of(rhinitisMed, ungroupedConflictMed));
		when(drugService.findDurCacheMapByItemSeqs(anyCollection()))
				.thenReturn(Map.of("ITEM_RHINITIS", durRhinitis, "ITEM_OTHER", durOther));

		List<MedicationResponse> groupFiltered = medicationService.getMedications(1L, 12L, true, "  비염약 ");
		assertThat(groupFiltered).hasSize(1);
		assertThat(groupFiltered.getFirst().medicationId()).isEqualTo(201L);
		assertThat(groupFiltered.getFirst().groupName()).isEqualTo("비염약");
		assertThat(groupFiltered.getFirst().warnings())
				.extracting(DrugWarningResponse::type)
				.contains(DrugSafetyWarningEvaluator.WARNING_TYPE_CONCOMITANT);
		assertThat(groupFiltered.getFirst().warnings().getFirst().conflictingMedicationId()).isEqualTo(202L);

		List<MedicationResponse> ungroupedFiltered = medicationService.getMedications(1L, 12L, true, "");
		assertThat(ungroupedFiltered).hasSize(1);
		assertThat(ungroupedFiltered.getFirst().medicationId()).isEqualTo(202L);
		assertThat(ungroupedFiltered.getFirst().groupName()).isNull();
		assertThat(ungroupedFiltered.getFirst().warnings())
				.extracting(DrugWarningResponse::conflictingMedicationId)
				.contains(201L);
	}

	@Test
	@DisplayName("약물 부분 수정 시 groupName은 생략/null 유지, 비공백 .trim() 갱신, 빈 문자열 전달 시 null로 해제된다")
	void updateMedicationPreservesTrimsAndClearsGroupName() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1980, 1, 1), null, false);
		Medication medication = Medication.builder()
				.profile(profile).displayName("코싹정").groupName("비염약")
				.dosageAmount(BigDecimal.ONE).dosageUnit(DosageUnit.TABLET).active(true).build();
		ReflectionTestUtils.setField(medication, "id", 205L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(205L, 12L))
				.thenReturn(Optional.of(medication));

		// 1. null 전달 시 기존 groupName 유지
		MedicationResponse kept = medicationService.updateMedication(
				1L, 12L, 205L,
				new MedicationUpdateRequest("코싹정2", null, null, null, null, null, null, null)
		);
		assertThat(kept.groupName()).isEqualTo("비염약");

		// 2. 공백 포함 문자열 전달 시 .trim() 저장
		MedicationResponse trimmed = medicationService.updateMedication(
				1L, 12L, 205L,
				new MedicationUpdateRequest(null, "  알레르기약  ", null, null, null, null, null, null)
		);
		assertThat(trimmed.groupName()).isEqualTo("알레르기약");

		// 3. 빈 문자열("") 전달 시 groupName null 해제
		MedicationResponse cleared = medicationService.updateMedication(
				1L, 12L, 205L,
				new MedicationUpdateRequest(null, "", null, null, null, null, null, null)
		);
		assertThat(cleared.groupName()).isNull();

		// 4. 다시 지정 후 공백 문자열("   ") 전달 시에도 null 해제
		medication.patchGroupName("비염약");
		MedicationResponse clearedBySpaces = medicationService.updateMedication(
				1L, 12L, 205L,
				new MedicationUpdateRequest(null, "   ", null, null, null, null, null, null)
		);
		assertThat(clearedBySpaces.groupName()).isNull();
	}

	@Test
	@DisplayName("고유 그룹명 목록 조회 시 공백/null을 제외하고 중복 제거·오름차순 정렬하여 반환한다")
	void getMedicationGroupsReturnsSortedDistinctNamesByActiveOnly() {
		User owner = createUser(1L, "owner@yakieum.com");
		Profile profile = createProfile(12L, owner, "어머니", LocalDate.of(1980, 1, 1), null, false);
		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findDistinctGroupNamesByProfileIdAndActiveTrue(12L))
				.thenReturn(List.of("해열·진통약", "고혈압약", "  비염약 ", "고혈압약", " "));
		when(medicationRepository.findDistinctGroupNamesByProfileId(12L))
				.thenReturn(List.of("과거감기약", "고혈압약", "비염약"));

		List<String> activeGroups = medicationService.getMedicationGroups(1L, 12L, true);
		assertThat(activeGroups).containsExactly("고혈압약", "비염약", "해열·진통약");

		List<String> allGroups = medicationService.getMedicationGroups(1L, 12L, false);
		assertThat(allGroups).containsExactly("고혈압약", "과거감기약", "비염약");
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
			String allergyMemo,
			boolean pregnantOrNursing
	) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.PARENT)
				.birthDate(birthDate)
				.allergyMemo(allergyMemo)
				.pregnantOrNursing(pregnantOrNursing)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private DrugCache createDrugCache(Long id, String itemSeq, String itemName, String etcOtcName) {
		DrugCache cache = DrugCache.builder()
				.itemSeq(itemSeq)
				.itemName(itemName)
				.entpName("테스트제약")
				.etcOtcName(etcOtcName)
				.dataSource(DrugDataSource.HYBRID)
				.efcyQesitm("해열·진통")
				.atpnWarnQesitm("아세트아미노펜 과민증 환자 복용 금지")
				.atpnQesitm("고령자 및 소아는 의사 또는 약사와 상의할 것")
				.intrcQesitm("알코올 병용 주의")
				.itemImageUrl("https://nedrug.mfds.go.kr/itemImage/" + itemSeq)
				.lastSyncedAt(OffsetDateTime.now())
				.build();
		ReflectionTestUtils.setField(cache, "id", id);
		return cache;
	}
}
