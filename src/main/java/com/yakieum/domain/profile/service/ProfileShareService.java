package com.yakieum.domain.profile.service;

import com.yakieum.domain.profile.dto.ProfileShareAcceptRequest;
import com.yakieum.domain.profile.dto.ProfileShareAcceptResponse;
import com.yakieum.domain.profile.dto.ProfileShareInviteRequest;
import com.yakieum.domain.profile.dto.ProfileShareInviteResponse;
import com.yakieum.domain.profile.dto.ProfileShareResponse;
import com.yakieum.domain.profile.dto.ProfileShareUpdateRequest;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 보호자 간 프로필 공유(ProfileShare) 초대 코드 발급·수락 및 권한·알림 관리 비즈니스 로직을 담당하는 서비스.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileShareService {

	public static final int DEFAULT_INVITE_VALID_HOURS = 24;
	private static final String INVITE_CODE_PREFIX = "YI-";
	private static final String INVITE_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
	private static final int MAX_CODE_GENERATION_ATTEMPTS = 10;

	private final SecureRandom secureRandom = new SecureRandom();

	private final ProfileShareRepository profileShareRepository;
	private final ProfileRepository profileRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;

	/**
	 * 보호자 공유 초대 코드를 발급한다 (POST /api/v1/profiles/{profileId}/shares/invite).
	 * 프로필 소유자(OWNER)만 수행할 수 있다.
	 */
	@Transactional
	public ProfileShareInviteResponse createInvite(
			Long userId,
			Long profileId,
			ProfileShareInviteRequest request
	) {
		Profile profile = profileAccessValidator.validateOwner(profileId, userId);

		ShareRole shareRole = (request != null && request.shareRole() != null)
				? request.shareRole()
				: ShareRole.CAREGIVER_EDITOR;
		boolean receiveMissedAlert = (request == null || request.receiveMissedAlert() == null)
				|| request.receiveMissedAlert();
		int validHours = (request != null && request.validHours() != null)
				? request.validHours()
				: DEFAULT_INVITE_VALID_HOURS;

		String inviteCode = generateUniqueInviteCode();
		OffsetDateTime inviteExpiresAt = OffsetDateTime.now().plusHours(validHours);

		ProfileShare share = ProfileShare.builder()
				.profile(profile)
				.shareRole(shareRole)
				.inviteCode(inviteCode)
				.inviteExpiresAt(inviteExpiresAt)
				.status(ShareStatus.PENDING)
				.receiveMissedAlert(receiveMissedAlert)
				.build();

		ProfileShare savedShare = profileShareRepository.save(share);
		return ProfileShareInviteResponse.from(savedShare);
	}

	/**
	 * 초대 코드로 프로필 공유를 수락한다 (POST /api/v1/profiles/shares/accept).
	 */
	@Transactional
	public ProfileShareAcceptResponse acceptInvite(Long userId, ProfileShareAcceptRequest request) {
		User acceptingUser = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		String normalizedCode = request.inviteCode().trim().toUpperCase(Locale.ROOT);
		ProfileShare invite = profileShareRepository.findWithProfileAndOwnerByInviteCode(normalizedCode)
				.orElseThrow(() -> new BusinessException(ErrorCode.SHARE_INVITE_INVALID));

		OffsetDateTime now = OffsetDateTime.now();
		if (invite.getStatus() != ShareStatus.PENDING
				|| (invite.getInviteExpiresAt() != null && invite.getInviteExpiresAt().isBefore(now))) {
			throw new BusinessException(ErrorCode.SHARE_INVITE_INVALID);
		}

		Profile profile = invite.getProfile();
		if (profile.getOwnerUser().getId().equals(userId)) {
			throw new BusinessException(ErrorCode.SHARE_ALREADY_MEMBER);
		}

		Optional<ProfileShare> existingShareOpt = profileShareRepository
				.findByProfileIdAndSharedUserId(profile.getId(), userId);
		if (existingShareOpt.isPresent()) {
			ProfileShare existingShare = existingShareOpt.get();
			if (existingShare.getStatus() == ShareStatus.ACCEPTED) {
				throw new BusinessException(ErrorCode.SHARE_ALREADY_MEMBER);
			}
			profileShareRepository.delete(existingShare);
			profileShareRepository.flush();
		}

		invite.accept(acceptingUser);
		return ProfileShareAcceptResponse.from(invite);
	}

	/**
	 * 특정 프로필의 공유 보호자 목록(ACCEPTED 및 유효 PENDING)을 조회한다 (GET /api/v1/profiles/{profileId}/shares).
	 */
	public List<ProfileShareResponse> getProfileShares(Long userId, Long profileId) {
		ProfileAccessContext context = profileAccessValidator.validateViewerOrAbove(profileId, userId);
		boolean includeInviteCode = context.myRole().isOwner();
		OffsetDateTime now = OffsetDateTime.now();

		return profileShareRepository.findAllWithSharedUserByProfileId(profileId).stream()
				.filter(share -> isActiveOrValidPending(share, now))
				.map(share -> ProfileShareResponse.of(share, includeInviteCode))
				.toList();
	}

	/**
	 * 공유 권한(CAREGIVER_EDITOR/VIEWER) 및 미복용 알림 설정을 수정한다 (PATCH /api/v1/profiles/{profileId}/shares/{shareId}).
	 * OWNER는 shareRole과 receiveMissedAlert를 모두 수정할 수 있고, 공유받은 본인은 receiveMissedAlert만 수정할 수 있다.
	 */
	@Transactional
	public ProfileShareResponse updateProfileShare(
			Long userId,
			Long profileId,
			Long shareId,
			ProfileShareUpdateRequest request
	) {
		ensureProfileExists(profileId);
		ProfileShare share = profileShareRepository.findWithDetailsByIdAndProfileId(shareId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED));

		if (share.getStatus() == ShareStatus.REVOKED) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}

		boolean isOwner = share.getProfile().getOwnerUser().getId().equals(userId);
		boolean isSharedSelf = isAcceptedSharedUser(share, userId);

		if (!isOwner && !isSharedSelf) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}

		if (!isOwner && request.shareRole() != null) {
			throw new BusinessException(ErrorCode.PROFILE_OWNER_ONLY);
		}

		share.updateShareSettings(
				isOwner ? request.shareRole() : null,
				request.receiveMissedAlert()
		);

		return ProfileShareResponse.of(share, isOwner);
	}

	/**
	 * 공유 권한을 회수(OWNER)하거나 공유에서 탈퇴(공유받은 본인)한다 (DELETE /api/v1/profiles/{profileId}/shares/{shareId}).
	 */
	@Transactional
	public void revokeOrLeaveShare(Long userId, Long profileId, Long shareId) {
		ensureProfileExists(profileId);
		ProfileShare share = profileShareRepository.findWithDetailsByIdAndProfileId(shareId, profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED));

		if (share.getStatus() == ShareStatus.REVOKED) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}

		boolean isOwner = share.getProfile().getOwnerUser().getId().equals(userId);
		boolean isSharedSelf = isAcceptedSharedUser(share, userId);

		if (!isOwner && !isSharedSelf) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}

		share.revoke();
	}

	private void ensureProfileExists(Long profileId) {
		if (!profileRepository.existsById(profileId)) {
			throw new BusinessException(ErrorCode.PROFILE_NOT_FOUND);
		}
	}

	private boolean isAcceptedSharedUser(ProfileShare share, Long userId) {
		return share.getStatus() == ShareStatus.ACCEPTED
				&& share.getSharedUser() != null
				&& share.getSharedUser().getId().equals(userId);
	}

	private boolean isActiveOrValidPending(ProfileShare share, OffsetDateTime now) {
		if (share.getStatus() == ShareStatus.ACCEPTED) {
			return true;
		}
		if (share.getStatus() == ShareStatus.PENDING) {
			return share.getInviteExpiresAt() == null || !share.getInviteExpiresAt().isBefore(now);
		}
		return false;
	}

	private String generateUniqueInviteCode() {
		for (int attempt = 0; attempt < MAX_CODE_GENERATION_ATTEMPTS; attempt++) {
			String candidate = INVITE_CODE_PREFIX + randomSegment(4) + "-" + randomSegment(4);
			if (!profileShareRepository.existsByInviteCode(candidate)) {
				return candidate;
			}
		}
		throw new BusinessException(ErrorCode.COMMON_INTERNAL_ERROR);
	}

	private String randomSegment(int length) {
		StringBuilder sb = new StringBuilder(length);
		for (int i = 0; i < length; i++) {
			int idx = secureRandom.nextInt(INVITE_CODE_ALPHABET.length());
			sb.append(INVITE_CODE_ALPHABET.charAt(idx));
		}
		return sb.toString();
	}
}
