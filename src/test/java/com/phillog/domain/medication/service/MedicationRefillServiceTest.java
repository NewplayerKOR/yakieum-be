package com.phillog.domain.medication.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.phillog.domain.medication.dto.MedicationRefillLogResponse;
import com.phillog.domain.medication.dto.MedicationRefillRequest;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import com.phillog.domain.medication.entity.MedicationRefillLog;
import com.phillog.domain.medication.repository.MedicationRefillLogRepository;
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
import com.phillog.domain.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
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
 * MedicationRefillService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class MedicationRefillServiceTest {

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private MedicationRefillLogRepository medicationRefillLogRepository;

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Spy
	private MedicationDepletionCalculator depletionCalculator = new MedicationDepletionCalculator();

	@InjectMocks
	private MedicationRefillService medicationRefillService;

	@Test
	@DisplayName("리필 등록 시 remainingQuantity/totalQuantity 가산, lastLowStockAlertDate 리셋 및 D-Day가 반환된다")
	void refillMedicationUpdatesQuantitiesResetsAlertDateAndComputesDepletion() {
		User owner = User.builder()
				.email("owner@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(owner, "id", 1L);

		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name("본인")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(profile, "id", 10L);

		Medication medication = Medication.builder()
				.profile(profile)
				.displayName("혈압약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("30.00"))
				.remainingQuantity(new BigDecimal("2.00"))
				.lastLowStockAlertDate(LocalDate.of(2026, 11, 19))
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", 201L);

		IntakeSchedule dailySchedule = IntakeSchedule.builder()
				.medication(medication)
				.profile(profile)
				.scheduleType(ScheduleType.TIME_SLOT)
				.timeSlot(TimeSlot.MORNING)
				.mealTiming(MealTiming.AFTER_MEAL)
				.plannedTime(LocalTime.of(8, 30))
				.daysOfWeekMask(IntakeSchedule.ALL_DAYS_MASK)
				.startDate(LocalDate.of(2026, 11, 1))
				.active(true)
				.build();

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(201L, 10L))
				.thenReturn(Optional.of(medication));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(medicationRefillLogRepository.save(any(MedicationRefillLog.class))).thenAnswer(inv -> {
			MedicationRefillLog entity = inv.getArgument(0);
			ReflectionTestUtils.setField(entity, "id", 4001L);
			return entity;
		});
		when(intakeScheduleRepository.findByMedicationIdAndActiveTrue(201L))
				.thenReturn(List.of(dailySchedule));

		MedicationRefillRequest request = new MedicationRefillRequest(
				new BigDecimal("30.00"),
				true,
				"내과 정기 재처방 30일분"
		);

		MedicationRefillLogResponse response = medicationRefillService.refillMedication(1L, 10L, 201L, request);

		assertThat(response.refillLogId()).isEqualTo(4001L);
		assertThat(response.previousRemaining()).isEqualByComparingTo("2.00");
		assertThat(response.newRemaining()).isEqualByComparingTo("32.00");
		assertThat(response.daysRemaining()).isEqualTo(32);
		assertThat(response.recordedByUserName()).isEqualTo("홍길동");
		assertThat(medication.getTotalQuantity()).isEqualByComparingTo("60.00");
		assertThat(medication.getLastLowStockAlertDate()).isNull();
	}

	@Test
	@DisplayName("updateTotalQuantity=false이면 remainingQuantity만 가산하고 totalQuantity는 변경하지 않는다")
	void refillMedicationKeepsTotalQuantityWhenUpdateTotalQuantityFalse() {
		User owner = User.builder()
				.email("owner@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(owner, "id", 1L);

		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name("본인")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(profile, "id", 10L);

		Medication medication = Medication.builder()
				.profile(profile)
				.displayName("비타민D")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.CAPSULE)
				.totalQuantity(new BigDecimal("60.00"))
				.remainingQuantity(null)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", 202L);

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(202L, 10L))
				.thenReturn(Optional.of(medication));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(medicationRefillLogRepository.save(any(MedicationRefillLog.class))).thenAnswer(inv -> {
			MedicationRefillLog entity = inv.getArgument(0);
			ReflectionTestUtils.setField(entity, "id", 4002L);
			return entity;
		});
		when(intakeScheduleRepository.findByMedicationIdAndActiveTrue(202L))
				.thenReturn(List.of());

		MedicationRefillLogResponse response = medicationRefillService.refillMedication(
				1L, 10L, 202L, new MedicationRefillRequest(new BigDecimal("15.00"), false, null)
		);

		assertThat(response.previousRemaining()).isNull();
		assertThat(response.newRemaining()).isEqualByComparingTo("15.00");
		assertThat(medication.getTotalQuantity()).isEqualByComparingTo("60.00");
		assertThat(response.daysRemaining()).isNull();
	}
}
