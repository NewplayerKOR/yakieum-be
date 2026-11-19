package com.phillog.domain.symptom.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.phillog.domain.intake.repository.IntakeLogRepository;
import com.phillog.domain.medication.repository.MedicationRepository;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.service.ProfileAccessValidator;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.symptom.dto.SymptomLogCreateRequest;
import com.phillog.domain.symptom.dto.SymptomLogResponse;
import com.phillog.domain.symptom.entity.SymptomLog;
import com.phillog.domain.symptom.entity.SymptomSeverity;
import com.phillog.domain.symptom.repository.SymptomLogRepository;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * SymptomLogService 단위 테스트 (소속 프로필 검증, 증상 태그 상한, CRUD).
 */
@ExtendWith(MockitoExtension.class)
class SymptomLogServiceTest {

	@Mock
	private SymptomLogRepository symptomLogRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private IntakeLogRepository intakeLogRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@InjectMocks
	private SymptomLogService symptomLogService;

	@Test
	@DisplayName("타 프로필 소속 medicationId로 이상반응 등록 시 404 MEDICATION_NOT_FOUND 예외가 발생한다")
	void createSymptomLogRejectsForeignMedicationId() {
		User owner = createUser(1L);
		Profile profile = createProfile(10L, owner);

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(medicationRepository.findWithDrugCacheByIdAndProfileId(999L, 10L))
				.thenReturn(Optional.empty());

		SymptomLogCreateRequest request = new SymptomLogCreateRequest(
				999L, null, OffsetDateTime.parse("2026-11-19T09:15:00+09:00"),
				SymptomSeverity.MILD, List.of("속쓰림"), "메모"
		);

		assertThatThrownBy(() -> symptomLogService.createSymptomLog(1L, 10L, request))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.MEDICATION_NOT_FOUND);
	}

	@Test
	@DisplayName("타 프로필 소속 intakeLogId로 이상반응 등록 시 404 INTAKE_LOG_NOT_FOUND 예외가 발생한다")
	void createSymptomLogRejectsForeignIntakeLogId() {
		User owner = createUser(1L);
		Profile profile = createProfile(10L, owner);

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(intakeLogRepository.findWithDetailsByIdAndProfileId(888L, 10L))
				.thenReturn(Optional.empty());

		SymptomLogCreateRequest request = new SymptomLogCreateRequest(
				null, 888L, OffsetDateTime.parse("2026-11-19T09:15:00+09:00"),
				SymptomSeverity.MODERATE, List.of("어지러움"), null
		);

		assertThatThrownBy(() -> symptomLogService.createSymptomLog(1L, 10L, request))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.INTAKE_LOG_NOT_FOUND);
	}

	@Test
	@DisplayName("증상 태그가 10개를 초과하면 400 COMMON_INVALID_INPUT 예외가 발생한다")
	void createSymptomLogRejectsMoreThanTenTags() {
		User owner = createUser(1L);
		Profile profile = createProfile(10L, owner);
		List<String> elevenTags = IntStream.rangeClosed(1, 11).mapToObj(i -> "증상" + i).toList();

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));

		SymptomLogCreateRequest request = new SymptomLogCreateRequest(
				null, null, OffsetDateTime.parse("2026-11-19T09:15:00+09:00"),
				SymptomSeverity.SEVERE, elevenTags, "다수 증상"
		);

		assertThatThrownBy(() -> symptomLogService.createSymptomLog(1L, 10L, request))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	@Test
	@DisplayName("이상반응 등록 시 증상 태그 공백 정리·중복 제거 후 저장 결과를 반환한다")
	void createSymptomLogNormalizesTagsAndReturnsResponse() {
		User owner = createUser(1L);
		Profile profile = createProfile(10L, owner);

		when(profileAccessValidator.validateEditorOrAbove(10L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(symptomLogRepository.save(any(SymptomLog.class))).thenAnswer(inv -> {
			SymptomLog entity = inv.getArgument(0);
			ReflectionTestUtils.setField(entity, "id", 5001L);
			return entity;
		});

		SymptomLogCreateRequest request = new SymptomLogCreateRequest(
				null,
				null,
				OffsetDateTime.parse("2026-11-19T09:15:00+09:00"),
				SymptomSeverity.MILD,
				List.of("  속쓰림 ", "졸림", "속쓰림", "  "),
				"  식전 복용 후 속쓰림  "
		);

		SymptomLogResponse response = symptomLogService.createSymptomLog(1L, 10L, request);

		assertThat(response.symptomLogId()).isEqualTo(5001L);
		assertThat(response.symptoms()).containsExactly("속쓰림", "졸림");
		assertThat(response.memo()).isEqualTo("식전 복용 후 속쓰림");
		assertThat(response.recordedByUserName()).isEqualTo("홍길동");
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
				.name("본인")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}
}
