package com.phillog.domain.profile.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.ProfileRole;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.entity.ShareRole;
import com.phillog.domain.profile.entity.ShareStatus;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.profile.repository.ProfileShareRepository;
import com.phillog.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * ProfileAccessValidator 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class ProfileAccessValidatorTest {

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private ProfileShareRepository profileShareRepository;

	@InjectMocks
	private ProfileAccessValidator profileAccessValidator;

	@Test
	@DisplayName("프로필 소유자(OWNER)는 VIEWER, EDITOR, OWNER 검증을 모두 통과한다")
	void ownerPassesAllValidations() {
		User owner = createUser(1L, "owner@phillog.com", "소유자");
		Profile profile = createProfile(10L, owner, "어머니", RelationshipType.PARENT);

		when(profileRepository.findWithOwnerById(10L)).thenReturn(Optional.of(profile));

		ProfileAccessContext viewerCtx = profileAccessValidator.validateViewerOrAbove(10L, 1L);
		ProfileAccessContext editorCtx = profileAccessValidator.validateEditorOrAbove(10L, 1L);
		Profile ownerResult = profileAccessValidator.validateOwner(10L, 1L);

		assertThat(viewerCtx.myRole()).isEqualTo(ProfileRole.OWNER);
		assertThat(editorCtx.myRole()).isEqualTo(ProfileRole.OWNER);
		assertThat(ownerResult.getId()).isEqualTo(10L);
	}

	@Test
	@DisplayName("ACCEPTED 상태의 CAREGIVER_EDITOR는 VIEWER 및 EDITOR 검증을 통과하지만 OWNER 검증에서는 차단된다")
	void caregiverEditorPassesViewerAndEditorButFailsOwner() {
		User owner = createUser(1L, "owner@phillog.com", "소유자");
		User caregiver = createUser(2L, "caregiver@phillog.com", "보호자");
		Profile profile = createProfile(10L, owner, "어머니", RelationshipType.PARENT);
		ProfileShare acceptedShare = ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.build();

		when(profileRepository.findWithOwnerById(10L)).thenReturn(Optional.of(profile));
		when(profileShareRepository.findByProfileIdAndSharedUserIdAndStatus(10L, 2L, ShareStatus.ACCEPTED))
				.thenReturn(Optional.of(acceptedShare));

		ProfileAccessContext viewerCtx = profileAccessValidator.validateViewerOrAbove(10L, 2L);
		ProfileAccessContext editorCtx = profileAccessValidator.validateEditorOrAbove(10L, 2L);

		assertThat(viewerCtx.myRole()).isEqualTo(ProfileRole.CAREGIVER_EDITOR);
		assertThat(editorCtx.myRole()).isEqualTo(ProfileRole.CAREGIVER_EDITOR);

		assertThatThrownBy(() -> profileAccessValidator.validateOwner(10L, 2L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_OWNER_ONLY);
	}

	@Test
	@DisplayName("ACCEPTED 상태의 VIEWER는 VIEWER 검증은 통과하지만 EDITOR 및 OWNER 검증에서는 403 예외가 발생한다")
	void viewerPassesViewerOnlyAndFailsEditorAndOwner() {
		User owner = createUser(1L, "owner@phillog.com", "소유자");
		User viewer = createUser(3L, "viewer@phillog.com", "열람자");
		Profile profile = createProfile(10L, owner, "어머니", RelationshipType.PARENT);
		ProfileShare viewerShare = ProfileShare.builder()
				.profile(profile)
				.sharedUser(viewer)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.build();

		when(profileRepository.findWithOwnerById(10L)).thenReturn(Optional.of(profile));
		when(profileShareRepository.findByProfileIdAndSharedUserIdAndStatus(10L, 3L, ShareStatus.ACCEPTED))
				.thenReturn(Optional.of(viewerShare));

		ProfileAccessContext viewerCtx = profileAccessValidator.validateViewerOrAbove(10L, 3L);
		assertThat(viewerCtx.myRole()).isEqualTo(ProfileRole.VIEWER);

		assertThatThrownBy(() -> profileAccessValidator.validateEditorOrAbove(10L, 3L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_ACCESS_DENIED);

		assertThatThrownBy(() -> profileAccessValidator.validateOwner(10L, 3L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_OWNER_ONLY);
	}

	@Test
	@DisplayName("공유받지 않은 제3자가 프로필에 접근하면 PROFILE_ACCESS_DENIED(403) 예외가 발생한다")
	void unauthorizedUserThrowsAccessDenied() {
		User owner = createUser(1L, "owner@phillog.com", "소유자");
		Profile profile = createProfile(10L, owner, "어머니", RelationshipType.PARENT);

		when(profileRepository.findWithOwnerById(10L)).thenReturn(Optional.of(profile));
		when(profileShareRepository.findByProfileIdAndSharedUserIdAndStatus(10L, 99L, ShareStatus.ACCEPTED))
				.thenReturn(Optional.empty());

		assertThatThrownBy(() -> profileAccessValidator.validateViewerOrAbove(10L, 99L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_ACCESS_DENIED);
	}

	@Test
	@DisplayName("존재하지 않는 프로필 ID에 접근하면 PROFILE_NOT_FOUND(404) 예외가 발생한다")
	void nonExistentProfileThrowsNotFound() {
		when(profileRepository.findWithOwnerById(999L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> profileAccessValidator.validateViewerOrAbove(999L, 1L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_NOT_FOUND);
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

	private Profile createProfile(Long id, User owner, String name, RelationshipType relationship) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(relationship)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}
}
