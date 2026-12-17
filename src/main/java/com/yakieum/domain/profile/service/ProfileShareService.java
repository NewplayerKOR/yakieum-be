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
 * 보호자 간 프로필 공유(ProfileShare) 초대 코드 발급·수락, 권한 변경 및 공유 해제를 담당하는 서비스이다.
 *
 * <p>초대 코드는 {@link SecureRandom}으로 혼동 문자를 제외한 8자리 코드(YI-XXXX-XXXX)로 생성하며,
 * 소유자(OWNER)의 권한 관리와 공유받은 보호자 본인의 알림 설정·공유 탈퇴 경계를 분리해 검증한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileShareService {

	// 요청에서 유효 시간을 생략했을 때 적용하는 기본 초대 만료 시간(24시간)이다.
	public static final int DEFAULT_INVITE_VALID_HOURS = 24;
	private static final String INVITE_CODE_PREFIX = "YI-";
	// 수동 입력 시 혼동하기 쉬운 문자(0, O, 1, I)를 제외한 초대 코드 문자 집합이다.
	private static final String INVITE_CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
	// 초대 코드 유니크 충돌 시 재생성을 시도하는 최대 횟수이다.
	private static final int MAX_CODE_GENERATION_ATTEMPTS = 10;

	private final SecureRandom secureRandom = new SecureRandom();

	private final ProfileShareRepository profileShareRepository;
	private final ProfileRepository profileRepository;
	private final UserRepository userRepository;
	private final ProfileAccessValidator profileAccessValidator;

	/**
	 * 보호자 공유 초대 코드를 발급한다 (POST /api/v1/profiles/{profileId}/shares/invite).
	 *
	 * <p>프로필 소유자(OWNER)만 수행할 수 있으며, 요청 본문이나 옵션이 생략되면
	 * 기본값(CAREGIVER_EDITOR, 미복용 알림 수신 true, 유효 시간 24시간)을 적용한다.
	 *
	 * @param userId 초대를 발급하는 인증 회원 ID
	 * @param profileId 공유 대상 프로필 ID
	 * @param request 초대 권한·알림·유효 시간 설정 요청(생략 가능)
	 * @return 발급된 초대 코드와 만료 시각을 담은 응답
	 * @throws BusinessException 프로필이 없거나 OWNER가 아니면 예외를 발생시킨다.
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
	 * 초대 코드를 검증해 프로필 공유를 수락한다 (POST /api/v1/profiles/shares/accept).
	 *
	 * <p>PENDING 상태와 만료 시각을 검증하고 소유자 본인의 자기 초대 수락 및 이미 ACCEPTED인 보호자의 중복 수락을 차단한다.
	 * 과거에 회수(REVOKED)된 이력이 남아 있으면 재초대 수락을 허용하기 위해 기존 이력을 선행 삭제한 뒤 수락한다.
	 *
	 * @param userId 초대를 수락하는 인증 회원 ID
	 * @param request 초대 코드 수락 요청
	 * @return 수락 완료된 공유 정보 응답
	 * @throws BusinessException 초대 코드가 유효하지 않거나 만료되었으면 {@link ErrorCode#SHARE_INVITE_INVALID},
	 *                           소유자 본인이거나 이미 공유 중인 보호자이면 {@link ErrorCode#SHARE_ALREADY_MEMBER}를 발생시킨다.
	 */
	@Transactional
	public ProfileShareAcceptResponse acceptInvite(Long userId, ProfileShareAcceptRequest request) {
		User acceptingUser = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		// 1단계: 사용자 입력 공백과 대소문자 차이를 정규화한 뒤 초대·프로필·소유자를 단일 쿼리로 조회한다.
		String normalizedCode = request.inviteCode().trim().toUpperCase(Locale.ROOT);
		ProfileShare invite = profileShareRepository.findWithProfileAndOwnerByInviteCode(normalizedCode)
				.orElseThrow(() -> new BusinessException(ErrorCode.SHARE_INVITE_INVALID));

		// 2단계: 대기(PENDING) 상태와 만료 시각을 확인하고, 소유자 본인의 자기 초대 수락을 차단한다.
		OffsetDateTime now = OffsetDateTime.now();
		if (invite.getStatus() != ShareStatus.PENDING
				|| (invite.getInviteExpiresAt() != null && invite.getInviteExpiresAt().isBefore(now))) {
			throw new BusinessException(ErrorCode.SHARE_INVITE_INVALID);
		}

		Profile profile = invite.getProfile();
		if (profile.getOwnerUser().getId().equals(userId)) {
			throw new BusinessException(ErrorCode.SHARE_ALREADY_MEMBER);
		}

		// 3단계: 기존 공유 이력을 확인해 중복 수락을 차단하고, 회수(REVOKED) 이력이 있으면 (profile_id, shared_user_id) 유니크 충돌을 막기 위해 선행 삭제 후 즉시 플러시한다.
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
	 * 특정 프로필의 공유 보호자 목록(ACCEPTED 및 유효한 PENDING)을 조회한다 (GET /api/v1/profiles/{profileId}/shares).
	 *
	 * <p>VIEWER 이상 권한이 필요하며, 미수락 초대 코드 문자열은 소유자(OWNER)에게만 노출한다.
	 *
	 * @param userId 조회를 요청한 인증 회원 ID
	 * @param profileId 조회 대상 프로필 ID
	 * @return 활성 공유 보호자 및 만료 전 대기 초대 목록
	 * @throws BusinessException 프로필이 없거나 VIEWER 이상 권한이 없으면 예외를 발생시킨다.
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
	 *
	 * <p>OWNER는 {@code shareRole}과 {@code receiveMissedAlert}를 모두 수정할 수 있고,
	 * 수락된 공유 보호자 본인은 자신의 {@code receiveMissedAlert}만 수정할 수 있다.
	 *
	 * @param userId 수정을 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param shareId 수정 대상 공유 레코드 ID
	 * @param request 공유 권한 및 알림 설정 수정 요청
	 * @return 수정 완료된 공유 정보 응답
	 * @throws BusinessException 접근 권한이 없거나 회수된 공유이면 {@link ErrorCode#PROFILE_ACCESS_DENIED},
	 *                           비소유자가 역할 변경을 시도하면 {@link ErrorCode#PROFILE_OWNER_ONLY}를 발생시킨다.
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

		// 이미 회수(REVOKED)된 공유 레코드는 수정 대상에서 제외한다.
		if (share.getStatus() == ShareStatus.REVOKED) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}

		boolean isOwner = share.getProfile().getOwnerUser().getId().equals(userId);
		boolean isSharedSelf = isAcceptedSharedUser(share, userId);

		if (!isOwner && !isSharedSelf) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}

		// 공유받은 보호자 본인은 알림 수신 여부만 조정할 수 있으며 자신의 권한 등급을 임의로 승격·변경할 수 없다.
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
	 * 공유 권한을 회수(OWNER)하거나 공유에서 탈퇴(공유받은 본인)하여 REVOKED 상태로 전환한다 (DELETE /api/v1/profiles/{profileId}/shares/{shareId}).
	 *
	 * @param userId 해제를 요청한 인증 회원 ID
	 * @param profileId 대상 프로필 ID
	 * @param shareId 해제 대상 공유 레코드 ID
	 * @throws BusinessException 프로필이 없으면 {@link ErrorCode#PROFILE_NOT_FOUND},
	 *                           소유자나 수락된 당사자가 아니거나 이미 회수된 공유이면 {@link ErrorCode#PROFILE_ACCESS_DENIED}를 발생시킨다.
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

	// 존재하지 않는 프로필(404)과 권한 거부(403) 에러 코드를 명확히 구분하기 위해 프로필 존재 여부를 먼저 확인한다.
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

	// DB 유니크 충돌 가능성을 피하기 위해 중복 검사를 통과할 때까지 제한 횟수 내에서 초대 코드를 생성한다.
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
