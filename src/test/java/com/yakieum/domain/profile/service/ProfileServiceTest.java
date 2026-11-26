package com.yakieum.domain.profile.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.profile.dto.ProfileCreateRequest;
import com.yakieum.domain.profile.dto.ProfileDetailResponse;
import com.yakieum.domain.profile.dto.ProfileSummaryResponse;
import com.yakieum.domain.profile.dto.ProfileUpdateRequest;
import com.yakieum.domain.profile.entity.AgeGroupWarningTarget;
import com.yakieum.domain.profile.entity.Gender;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * ProfileService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private ProfileShareRepository profileShareRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private IntakeLogRepository intakeLogRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

	@InjectMocks
	private ProfileService profileService;

	@Test
	@DisplayName("슬롯 시각과 유예 시간 미입력 시 기본값(08:00, 12:30, 18:30, 22:30, 120분)이 적용되고 고령자(SENIOR) 연령대가 계산된다")
	void createProfileAppliesDefaultsAndCalculatesAgeGroup() {
		User owner = createUser(1L, "user@yakieum.com", "홍길동");
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(profileRepository.save(any(Profile.class))).thenAnswer(invocation -> {
			Profile saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 12L);
			return saved;
		});

		ProfileCreateRequest request = new ProfileCreateRequest(
				"어머니",
				RelationshipType.PARENT,
				LocalDate.now().minusYears(74),
				Gender.FEMALE,
				null,
				"페니실린 발진",
				null,
				null,
				null,
				null,
				null
		);

		ProfileDetailResponse response = profileService.createProfile(1L, request);

		assertThat(response.profileId()).isEqualTo(12L);
		assertThat(response.ownerUserId()).isEqualTo(1L);
		assertThat(response.name()).isEqualTo("어머니");
		assertThat(response.relationship()).isEqualTo(RelationshipType.PARENT);
		assertThat(response.age()).isEqualTo(74);
		assertThat(response.ageGroupWarningTarget()).isEqualTo(AgeGroupWarningTarget.SENIOR);
		assertThat(response.pregnantOrNursing()).isFalse();
		assertThat(response.morningSlotTime()).isEqualTo(LocalTime.of(8, 0));
		assertThat(response.lunchSlotTime()).isEqualTo(LocalTime.of(12, 30));
		assertThat(response.dinnerSlotTime()).isEqualTo(LocalTime.of(18, 30));
		assertThat(response.bedtimeSlotTime()).isEqualTo(LocalTime.of(22, 30));
		assertThat(response.missedThresholdMinutes()).isEqualTo(120);
		assertThat(response.myRole()).isEqualTo(ProfileRole.OWNER);
	}

	@Test
	@DisplayName("만 12세 미만 프로필 생성 시 CHILD, 생년월일 미입력 시 UNKNOWN 연령대로 판정한다")
	void createProfileAgeGroupChildAndUnknown() {
		User owner = createUser(1L, "user@yakieum.com", "홍길동");
		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(profileRepository.save(any(Profile.class))).thenAnswer(invocation -> {
			Profile saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 13L);
			return saved;
		});

		ProfileCreateRequest childRequest = new ProfileCreateRequest(
				"민준이",
				RelationshipType.CHILD,
				LocalDate.now().minusYears(7),
				Gender.MALE,
				false,
				null,
				LocalTime.of(8, 30),
				LocalTime.of(12, 30),
				LocalTime.of(18, 30),
				LocalTime.of(21, 0),
				90
		);

		ProfileDetailResponse childResponse = profileService.createProfile(1L, childRequest);
		assertThat(childResponse.age()).isEqualTo(7);
		assertThat(childResponse.ageGroupWarningTarget()).isEqualTo(AgeGroupWarningTarget.CHILD);

		ProfileCreateRequest unknownRequest = new ProfileCreateRequest(
				"환자A",
				RelationshipType.PATIENT,
				null,
				null,
				true,
				null,
				null,
				null,
				null,
				null,
				null
		);

		ProfileDetailResponse unknownResponse = profileService.createProfile(1L, unknownRequest);
		assertThat(unknownResponse.age()).isNull();
		assertThat(unknownResponse.ageGroupWarningTarget()).isEqualTo(AgeGroupWarningTarget.UNKNOWN);
		assertThat(unknownResponse.pregnantOrNursing()).isTrue();
	}

	@Test
	@DisplayName("접근 가능한 프로필 목록 조회 시 내 소유 프로필과 공유 수락(ACCEPTED) 프로필을 함께 반환한다")
	void getAccessibleProfilesReturnsOwnedAndAcceptedSharedProfiles() {
		User me = createUser(1L, "me@yakieum.com", "홍길동");
		User sibling = createUser(2L, "sibling@yakieum.com", "홍길순");

		Profile selfProfile = Profile.builder()
				.ownerUser(me)
				.name("홍길동")
				.relationship(RelationshipType.SELF)
				.birthDate(LocalDate.now().minusYears(35))
				.build();
		ReflectionTestUtils.setField(selfProfile, "id", 10L);

		Profile sharedParentProfile = Profile.builder()
				.ownerUser(sibling)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.now().minusYears(70))
				.build();
		ReflectionTestUtils.setField(sharedParentProfile, "id", 12L);

		ProfileShare acceptedShare = ProfileShare.builder()
				.profile(sharedParentProfile)
				.sharedUser(me)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.build();

		when(profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(1L))
				.thenReturn(List.of(selfProfile));
		when(profileShareRepository.findAllWithProfileBySharedUserIdAndStatus(1L, ShareStatus.ACCEPTED))
				.thenReturn(List.of(acceptedShare));
		when(profileShareRepository.existsByProfileIdAndStatus(10L, ShareStatus.ACCEPTED))
				.thenReturn(false);
		when(medicationRepository.countByProfileIdAndActiveTrue(10L)).thenReturn(2L);
		when(medicationRepository.countByProfileIdAndActiveTrue(12L)).thenReturn(4L);

		List<ProfileSummaryResponse> result = profileService.getAccessibleProfiles(1L);

		assertThat(result).hasSize(2);

		ProfileSummaryResponse ownedSummary = result.get(0);
		assertThat(ownedSummary.profileId()).isEqualTo(10L);
		assertThat(ownedSummary.myRole()).isEqualTo(ProfileRole.OWNER);
		assertThat(ownedSummary.isShared()).isFalse();
		assertThat(ownedSummary.ownerName()).isNull();
		assertThat(ownedSummary.activeMedicationCount()).isEqualTo(2L);
		assertThat(ownedSummary.ageGroupWarningTarget()).isEqualTo(AgeGroupWarningTarget.ADULT);

		ProfileSummaryResponse sharedSummary = result.get(1);
		assertThat(sharedSummary.profileId()).isEqualTo(12L);
		assertThat(sharedSummary.myRole()).isEqualTo(ProfileRole.CAREGIVER_EDITOR);
		assertThat(sharedSummary.isShared()).isTrue();
		assertThat(sharedSummary.ownerName()).isEqualTo("홍길순");
		assertThat(sharedSummary.activeMedicationCount()).isEqualTo(4L);
		assertThat(sharedSummary.ageGroupWarningTarget()).isEqualTo(AgeGroupWarningTarget.SENIOR);
	}

	@Test
	@DisplayName("프로필 부분 수정(PATCH) 시 전달된 슬롯 시각과 정보만 변경된다")
	void updateProfileUpdatesProvidedFieldsOnly() {
		User owner = createUser(1L, "user@yakieum.com", "홍길동");
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.birthDate(LocalDate.of(1952, 3, 10))
				.gender(Gender.FEMALE)
				.allergyMemo("기존 메모")
				.build();
		ReflectionTestUtils.setField(profile, "id", 12L);

		when(profileAccessValidator.validateEditorOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));

		ProfileUpdateRequest updateRequest = new ProfileUpdateRequest(
				"어머니(본가)",
				null,
				null,
				null,
				true,
				"페니실린 알레르기 추가",
				LocalTime.of(7, 30),
				null,
				LocalTime.of(18, 0),
				null,
				90
		);

		ProfileDetailResponse response = profileService.updateProfile(1L, 12L, updateRequest);

		assertThat(response.name()).isEqualTo("어머니(본가)");
		assertThat(response.relationship()).isEqualTo(RelationshipType.PARENT);
		assertThat(response.pregnantOrNursing()).isTrue();
		assertThat(response.allergyMemo()).isEqualTo("페니실린 알레르기 추가");
		assertThat(response.morningSlotTime()).isEqualTo(LocalTime.of(7, 30));
		assertThat(response.lunchSlotTime()).isEqualTo(LocalTime.of(12, 30));
		assertThat(response.dinnerSlotTime()).isEqualTo(LocalTime.of(18, 0));
		assertThat(response.bedtimeSlotTime()).isEqualTo(LocalTime.of(22, 30));
		assertThat(response.missedThresholdMinutes()).isEqualTo(90);
	}

	@Test
	@DisplayName("기본 본인(SELF) 프로필 삭제 시도 시 PROFILE_SELF_DELETE_FORBIDDEN(400) 예외가 발생한다")
	void deleteSelfProfileThrowsForbidden() {
		User owner = createUser(1L, "user@yakieum.com", "홍길동");
		Profile selfProfile = Profile.builder()
				.ownerUser(owner)
				.name("홍길동")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(selfProfile, "id", 10L);

		when(profileAccessValidator.validateOwner(10L, 1L)).thenReturn(selfProfile);

		assertThatThrownBy(() -> profileService.deleteProfile(1L, 10L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN);
	}

	@Test
	@DisplayName("일반 가족 프로필(PARENT) 삭제 시 연관 데이터 정리 후 프로필이 삭제된다")
	void deleteNonSelfProfileDeletesAssociatedRecordsAndProfile() {
		User owner = createUser(1L, "user@yakieum.com", "홍길동");
		Profile parentProfile = Profile.builder()
				.ownerUser(owner)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(parentProfile, "id", 12L);

		when(profileAccessValidator.validateOwner(12L, 1L)).thenReturn(parentProfile);

		profileService.deleteProfile(1L, 12L);

		verify(intakeLogRepository).deleteByProfileId(12L);
		verify(intakeScheduleRepository).deleteByProfileId(12L);
		verify(medicationRepository).deleteByProfileId(12L);
		verify(profileShareRepository).deleteByProfileId(12L);
		verify(profileRepository).delete(parentProfile);
	}

	private User createUser(Long id, String email, String name) {
		User user = User.builder()
				.email(email)
				.name(name)
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}
}
