package com.yakieum.domain.profile.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.profile.dto.ProfileShareAcceptRequest;
import com.yakieum.domain.profile.dto.ProfileShareAcceptResponse;
import com.yakieum.domain.profile.dto.ProfileShareInviteRequest;
import com.yakieum.domain.profile.dto.ProfileShareInviteResponse;
import com.yakieum.domain.profile.dto.ProfileShareResponse;
import com.yakieum.domain.profile.dto.ProfileShareUpdateRequest;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * ProfileShareService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class ProfileShareServiceTest {

	@Mock
	private ProfileShareRepository profileShareRepository;

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileAccessValidator profileAccessValidator;

	@InjectMocks
	private ProfileShareService profileShareService;

	@Test
	@DisplayName("프로필 소유자(OWNER)가 초대 코드를 발급하면 PL-XXXX-XXXX 형식의 PENDING 초대 코드가 생성된다")
	void createInviteGeneratesUniqueCodeAndPendingStatus() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		Profile profile = createProfile(12L, owner, "어머니");

		when(profileAccessValidator.validateOwner(12L, 1L)).thenReturn(profile);
		when(profileShareRepository.existsByInviteCode(anyString())).thenReturn(false);
		when(profileShareRepository.save(any(ProfileShare.class))).thenAnswer(invocation -> {
			ProfileShare saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 50L);
			return saved;
		});

		ProfileShareInviteRequest request = new ProfileShareInviteRequest(
				ShareRole.CAREGIVER_EDITOR,
				true,
				24
		);

		ProfileShareInviteResponse response = profileShareService.createInvite(1L, 12L, request);

		assertThat(response.shareId()).isEqualTo(50L);
		assertThat(response.profileId()).isEqualTo(12L);
		assertThat(response.inviteCode()).matches("^PL-[0-9A-Z]{4}-[0-9A-Z]{4}$");
		assertThat(response.shareRole()).isEqualTo(ShareRole.CAREGIVER_EDITOR);
		assertThat(response.receiveMissedAlert()).isTrue();
		assertThat(response.status()).isEqualTo(ShareStatus.PENDING);
		assertThat(response.inviteExpiresAt()).isAfter(OffsetDateTime.now().plusHours(23));
	}

	@Test
	@DisplayName("유효한 초대 코드를 수락하면 ACCEPTED 상태로 전환되고 공유 대상 프로필 정보가 반환된다")
	void acceptInviteTransitionsToAccepted() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User caregiver = createUser(2L, "caregiver@phillog.com", "김보호");
		Profile profile = createProfile(12L, owner, "어머니");

		ProfileShare invite = ProfileShare.builder()
				.profile(profile)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.inviteCode("PL-9F8A-2C4B")
				.inviteExpiresAt(OffsetDateTime.now().plusHours(12))
				.status(ShareStatus.PENDING)
				.receiveMissedAlert(true)
				.build();
		ReflectionTestUtils.setField(invite, "id", 50L);

		when(userRepository.findById(2L)).thenReturn(Optional.of(caregiver));
		when(profileShareRepository.findWithProfileAndOwnerByInviteCode("PL-9F8A-2C4B"))
				.thenReturn(Optional.of(invite));
		when(profileShareRepository.findByProfileIdAndSharedUserId(12L, 2L))
				.thenReturn(Optional.empty());

		ProfileShareAcceptResponse response = profileShareService.acceptInvite(
				2L,
				new ProfileShareAcceptRequest("pl-9f8a-2c4b")
		);

		assertThat(response.shareId()).isEqualTo(50L);
		assertThat(response.profileId()).isEqualTo(12L);
		assertThat(response.profileName()).isEqualTo("어머니");
		assertThat(response.ownerName()).isEqualTo("홍길동");
		assertThat(response.shareRole()).isEqualTo(ShareRole.CAREGIVER_EDITOR);
		assertThat(response.status()).isEqualTo(ShareStatus.ACCEPTED);
		assertThat(invite.getSharedUser().getId()).isEqualTo(2L);
	}

	@Test
	@DisplayName("만료된 초대 코드(inviteExpiresAt 경과) 수락 시도 시 SHARE_INVITE_INVALID(400) 예외가 발생한다")
	void acceptExpiredInviteThrowsShareInviteInvalid() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User caregiver = createUser(2L, "caregiver@phillog.com", "김보호");
		Profile profile = createProfile(12L, owner, "어머니");

		ProfileShare expiredInvite = ProfileShare.builder()
				.profile(profile)
				.shareRole(ShareRole.VIEWER)
				.inviteCode("PL-EXPI-RED1")
				.inviteExpiresAt(OffsetDateTime.now().minusMinutes(5))
				.status(ShareStatus.PENDING)
				.build();

		when(userRepository.findById(2L)).thenReturn(Optional.of(caregiver));
		when(profileShareRepository.findWithProfileAndOwnerByInviteCode("PL-EXPI-RED1"))
				.thenReturn(Optional.of(expiredInvite));

		assertThatThrownBy(() -> profileShareService.acceptInvite(
				2L,
				new ProfileShareAcceptRequest("PL-EXPI-RED1")
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SHARE_INVITE_INVALID);
	}

	@Test
	@DisplayName("소유자 본인이 초대 코드를 수락하거나 이미 ACCEPTED 상태인 회원이 중복 수락하면 SHARE_ALREADY_MEMBER(409) 예외가 발생한다")
	void acceptInviteByOwnerOrExistingMemberThrowsConflict() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User caregiver = createUser(2L, "caregiver@phillog.com", "김보호");
		Profile profile = createProfile(12L, owner, "어머니");

		ProfileShare invite = ProfileShare.builder()
				.profile(profile)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.inviteCode("PL-9F8A-2C4B")
				.inviteExpiresAt(OffsetDateTime.now().plusHours(12))
				.status(ShareStatus.PENDING)
				.build();

		when(userRepository.findById(1L)).thenReturn(Optional.of(owner));
		when(profileShareRepository.findWithProfileAndOwnerByInviteCode("PL-9F8A-2C4B"))
				.thenReturn(Optional.of(invite));

		assertThatThrownBy(() -> profileShareService.acceptInvite(
				1L,
				new ProfileShareAcceptRequest("PL-9F8A-2C4B")
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SHARE_ALREADY_MEMBER);

		ProfileShare existingAccepted = ProfileShare.builder()
				.profile(profile)
				.sharedUser(caregiver)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.build();

		when(userRepository.findById(2L)).thenReturn(Optional.of(caregiver));
		when(profileShareRepository.findByProfileIdAndSharedUserId(12L, 2L))
				.thenReturn(Optional.of(existingAccepted));

		assertThatThrownBy(() -> profileShareService.acceptInvite(
				2L,
				new ProfileShareAcceptRequest("PL-9F8A-2C4B")
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.SHARE_ALREADY_MEMBER);
	}

	@Test
	@DisplayName("공유 목록 조회 시 ACCEPTED 및 미만료 PENDING 항목만 반환하고, 비소유자에게는 inviteCode를 숨긴다")
	void getProfileSharesFiltersExpiredAndMasksInviteCodeForNonOwner() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User viewer = createUser(2L, "viewer@phillog.com", "김열람");
		Profile profile = createProfile(12L, owner, "어머니");

		ProfileShare acceptedShare = ProfileShare.builder()
				.profile(profile)
				.sharedUser(viewer)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();
		ReflectionTestUtils.setField(acceptedShare, "id", 51L);

		ProfileShare validPending = ProfileShare.builder()
				.profile(profile)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.inviteCode("PL-VALI-D123")
				.inviteExpiresAt(OffsetDateTime.now().plusHours(5))
				.status(ShareStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(validPending, "id", 52L);

		ProfileShare expiredPending = ProfileShare.builder()
				.profile(profile)
				.shareRole(ShareRole.VIEWER)
				.inviteCode("PL-EXPI-RED9")
				.inviteExpiresAt(OffsetDateTime.now().minusHours(1))
				.status(ShareStatus.PENDING)
				.build();
		ReflectionTestUtils.setField(expiredPending, "id", 53L);

		when(profileShareRepository.findAllWithSharedUserByProfileId(12L))
				.thenReturn(List.of(acceptedShare, validPending, expiredPending));

		when(profileAccessValidator.validateViewerOrAbove(12L, 1L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.OWNER));
		List<ProfileShareResponse> ownerList = profileShareService.getProfileShares(1L, 12L);
		assertThat(ownerList).hasSize(2);
		assertThat(ownerList.get(1).inviteCode()).isEqualTo("PL-VALI-D123");

		when(profileAccessValidator.validateViewerOrAbove(12L, 2L))
				.thenReturn(new ProfileAccessContext(profile, ProfileRole.VIEWER));
		List<ProfileShareResponse> viewerList = profileShareService.getProfileShares(2L, 12L);
		assertThat(viewerList).hasSize(2);
		assertThat(viewerList.get(1).inviteCode()).isNull();
	}

	@Test
	@DisplayName("OWNER는 shareRole과 알림 설정을 모두 변경할 수 있지만, 공유받은 본인이 shareRole 변경을 요청하면 403 예외가 발생한다")
	void updateProfileSharePermissionsForOwnerAndSharedSelf() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User sharedUser = createUser(2L, "shared@phillog.com", "김보호");
		Profile profile = createProfile(12L, owner, "어머니");

		ProfileShare share = ProfileShare.builder()
				.profile(profile)
				.sharedUser(sharedUser)
				.shareRole(ShareRole.CAREGIVER_EDITOR)
				.status(ShareStatus.ACCEPTED)
				.receiveMissedAlert(true)
				.build();
		ReflectionTestUtils.setField(share, "id", 50L);

		when(profileRepository.existsById(12L)).thenReturn(true);
		when(profileShareRepository.findWithDetailsByIdAndProfileId(50L, 12L))
				.thenReturn(Optional.of(share));

		// 공유받은 본인이 알림 수신 여부만 변경 -> 성공
		ProfileShareResponse selfUpdated = profileShareService.updateProfileShare(
				2L,
				12L,
				50L,
				new ProfileShareUpdateRequest(null, false)
		);
		assertThat(selfUpdated.receiveMissedAlert()).isFalse();
		assertThat(selfUpdated.shareRole()).isEqualTo(ShareRole.CAREGIVER_EDITOR);

		// 공유받은 본인이 shareRole 변경 시도 -> PROFILE_OWNER_ONLY(403)
		assertThatThrownBy(() -> profileShareService.updateProfileShare(
				2L,
				12L,
				50L,
				new ProfileShareUpdateRequest(ShareRole.VIEWER, true)
		))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_OWNER_ONLY);

		// OWNER가 shareRole을 VIEWER로 변경 -> 성공
		ProfileShareResponse ownerUpdated = profileShareService.updateProfileShare(
				1L,
				12L,
				50L,
				new ProfileShareUpdateRequest(ShareRole.VIEWER, true)
		);
		assertThat(ownerUpdated.shareRole()).isEqualTo(ShareRole.VIEWER);
		assertThat(ownerUpdated.receiveMissedAlert()).isTrue();
	}

	@Test
	@DisplayName("OWNER 또는 공유받은 본인이 공유 해제를 요청하면 REVOKED 상태로 전환되며, 제3자 요청 시 403 예외가 발생한다")
	void revokeOrLeaveShareTransitionsToRevokedAndBlocksStranger() {
		User owner = createUser(1L, "owner@phillog.com", "홍길동");
		User sharedUser = createUser(2L, "shared@phillog.com", "김보호");
		Profile profile = createProfile(12L, owner, "어머니");

		ProfileShare share = ProfileShare.builder()
				.profile(profile)
				.sharedUser(sharedUser)
				.shareRole(ShareRole.VIEWER)
				.status(ShareStatus.ACCEPTED)
				.build();
		ReflectionTestUtils.setField(share, "id", 50L);

		when(profileRepository.existsById(12L)).thenReturn(true);
		when(profileShareRepository.findWithDetailsByIdAndProfileId(50L, 12L))
				.thenReturn(Optional.of(share));

		assertThatThrownBy(() -> profileShareService.revokeOrLeaveShare(99L, 12L, 50L))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.PROFILE_ACCESS_DENIED);

		profileShareService.revokeOrLeaveShare(2L, 12L, 50L);
		assertThat(share.getStatus()).isEqualTo(ShareStatus.REVOKED);
		verify(profileShareRepository, times(2)).findWithDetailsByIdAndProfileId(50L, 12L);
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

	private Profile createProfile(Long id, User owner, String name) {
		Profile profile = Profile.builder()
				.ownerUser(owner)
				.name(name)
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(profile, "id", id);
		return profile;
	}
}
