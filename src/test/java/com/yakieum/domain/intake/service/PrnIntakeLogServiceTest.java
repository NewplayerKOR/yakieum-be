package com.yakieum.domain.intake.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.dto.PrnIntakeCreateRequest;
import com.yakieum.domain.intake.dto.PrnIntakeLogResponse;
import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import com.yakieum.domain.medication.repository.MedicationRepository;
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
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PrnIntakeLogService 단위 테스트 (PRN 비대상 차단, 최소 간격·1일 최대 횟수 안전 가드, 수량 차감/복원, 대리 알림).
 */
@ExtendWith(MockitoExtension.class)
class PrnIntakeLogServiceTest {

	@Mock
	private PrnIntakeLogRepository prnIntakeLogRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private ProfileShareRepository profileShareRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

	@InjectMocks
	private PrnIntakeLogService prnIntakeLogService;

	@Test
	@DisplayName("prn=false 정기 약물에 PRN 복용 기록 요청 시 400 MEDICATION_NOT_PRN 예외가 발생한다")
	void createPrnIntakeLogRejectsNonPrnMedication() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "본인");
		Medication regularMed = createMedication(100L, profile, "혈압약", false, null, null, "30.00");

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(100L, 10L))
				.thenReturn(Optional.of(regularMed));

		PrnIntakeCreateRequest request = new PrnIntakeCreateRequest(100L, null, null, null, false);

		assertThatThrownBy(() -> prnIntakeLogService.createPrnIntakeLog(1L, 10L, request))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.MEDICATION_NOT_PRN);
	}

	@Test
	@DisplayName("최소 복용 간격 미경과 상태에서 force=false이면 409 PRN_SAFETY_GUARD_TRIGGERED로 차단된다")
	void createPrnIntakeLogBlocksWhenMinIntervalNotElapsed() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "본인");
		Medication prnMed = createMedication(101L, profile, "타이레놀정", true, 4, 4, "10.00");

		OffsetDateTime previousTakenAt = OffsetDateTime.parse("2026-11-19T10:00:00+09:00");
		OffsetDateTime newTakenAt = OffsetDateTime.parse("2026-11-19T12:30:00+09:00");
		PrnIntakeLog previousLog = PrnIntakeLog.builder()
				.profile(profile)
				.medication(prnMed)
				.checkedByUser(owner)
				.takenAt(previousTakenAt)
				.dosageAmount(new BigDecimal("1.00"))
				.build();

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(101L, 10L))
				.thenReturn(Optional.of(prnMed));
		when(prnIntakeLogRepository.findTopByMedicationIdAndTakenAtLessThanEqualOrderByTakenAtDescIdDesc(101L, newTakenAt))
				.thenReturn(Optional.of(previousLog));

		PrnIntakeCreateRequest request = new PrnIntakeCreateRequest(101L, null, newTakenAt, "두통", false);

		assertThatThrownBy(() -> prnIntakeLogService.createPrnIntakeLog(1L, 10L, request))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.PRN_SAFETY_GUARD_TRIGGERED);
	}

	@Test
	@DisplayName("1일 최대 횟수 도달 상태에서 force=true로 요청하면 safetyOverride=true로 저장되고 수량 차감 및 보호자 알림이 발행된다")
	void createPrnIntakeLogAllowsForceOverrideAndPublishesAlert() {
		User owner = createUser(1L, "owner@yakieum.com", "어머니");
		User caregiver = createUser(2L, "caregiver@yakieum.com", "김보호");
		Profile profile = createProfile(10L, owner, "어머니");
		Medication prnMed = createMedication(101L, profile, "타이레놀정", true, 4, 2, "10.00");

		OffsetDateTime takenAt = OffsetDateTime.parse("2026-11-19T18:00:00+09:00");
		ProfileShare share = ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();

		when(profileAccessValidator.validateEditorOrAbove(10L, 2L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.CAREGIVER_EDITOR));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(101L, 10L))
				.thenReturn(Optional.of(prnMed));
		when(prnIntakeLogRepository.findTopByMedicationIdAndTakenAtLessThanEqualOrderByTakenAtDescIdDesc(101L, takenAt))
				.thenReturn(Optional.empty());
		when(prnIntakeLogRepository.countByMedicationIdAndTakenAtGreaterThanEqualAndTakenAtLessThan(
				eq(101L), any(OffsetDateTime.class), any(OffsetDateTime.class)))
				.thenReturn(2L);
		when(userRepository.findById(2L)).thenReturn(Optional.of(caregiver));
		when(prnIntakeLogRepository.save(any(PrnIntakeLog.class))).thenAnswer(inv -> {
			PrnIntakeLog entity = inv.getArgument(0);
			ReflectionTestUtils.setField(entity, "id", 3001L);
			return entity;
		});
		when(profileShareRepository.findAcceptedAlertTargetsByProfileId(10L))
				.thenReturn(List.of(share));

		PrnIntakeCreateRequest request = new PrnIntakeCreateRequest(
				101L, new BigDecimal("2.00"), takenAt, "고열", true
		);

		PrnIntakeLogResponse response = prnIntakeLogService.createPrnIntakeLog(2L, 10L, request);

		assertThat(response.prnLogId()).isEqualTo(3001L);
		assertThat(response.safetyOverride()).isTrue();
		assertThat(response.remainingQuantity()).isEqualByComparingTo("8.00");
		assertThat(response.checkedByUserName()).isEqualTo("김보호");

		ArgumentCaptor<WebPushDispatchEvent> eventCaptor = ArgumentCaptor.forClass(WebPushDispatchEvent.class);
		verify(applicationEventPublisher).publishEvent(eventCaptor.capture());
		WebPushDispatchEvent event = eventCaptor.getValue();
		assertThat(event.targetUserIds()).containsExactly(1L);
		assertThat(event.payload().data()).containsEntry("type", "CAREGIVER_TAKEN_ALERT");
	}

	@Test
	@DisplayName("PRN 기록 삭제 시 차감했던 복용량만큼 Medication.remainingQuantity가 복원된다")
	void deletePrnIntakeLogRestoresRemainingQuantity() {
		User owner = createUser(1L, "owner@yakieum.com", "홍길동");
		Profile profile = createProfile(10L, owner, "본인");
		Medication prnMed = createMedication(101L, profile, "타이레놀정", true, 4, 4, "8.00");
		PrnIntakeLog prnLog = PrnIntakeLog.builder()
				.profile(profile)
				.medication(prnMed)
				.checkedByUser(owner)
				.takenAt(OffsetDateTime.parse("2026-11-19T14:00:00+09:00"))
				.dosageAmount(new BigDecimal("1.50"))
				.build();
		ReflectionTestUtils.setField(prnLog, "id", 3002L);

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(prnIntakeLogRepository.findWithDetailsByIdAndProfileId(3002L, 10L))
				.thenReturn(Optional.of(prnLog));

		prnIntakeLogService.deletePrnIntakeLog(1L, 10L, 3002L);

		assertThat(prnMed.getRemainingQuantity()).isEqualByComparingTo("9.50");
		verify(prnIntakeLogRepository).delete(prnLog);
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

	private Profile createProfile(Long id, User owner, String name) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}

	private Medication createMedication(
			Long id,
			Profile profile,
			String name,
			boolean prn,
			Integer minIntervalHours,
			Integer maxDailyDoses,
			String remaining
	) {
		Medication medication = Medication.builder()
				.profile(profile)
				.displayName(name)
				.groupName("상비약")
				.dosageAmount(new BigDecimal("1.00"))
				.dosageUnit(DosageUnit.TABLET)
				.totalQuantity(new BigDecimal("10.00"))
				.remainingQuantity(new BigDecimal(remaining))
				.prn(prn)
				.minIntervalHours(minIntervalHours)
				.maxDailyDoses(maxDailyDoses)
				.active(true)
				.build();
		ReflectionTestUtils.setField(medication, "id", id);
		return medication;
	}
}
