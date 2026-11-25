package com.yakieum.domain.profile.service;

import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 프로필 접근 권한(OWNER, CAREGIVER_EDITOR, VIEWER)을 검증하는 공통 컴포넌트 (SRS.md 5.4절).
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileAccessValidator {

	private final ProfileRepository profileRepository;
	private final ProfileShareRepository profileShareRepository;

	/**
	 * 프로필 조회 권한(VIEWER 이상: OWNER, CAREGIVER_EDITOR, VIEWER)을 검증한다.
	 */
	public ProfileAccessContext validateViewerOrAbove(Long profileId, Long userId) {
		Profile profile = findProfileOrThrow(profileId);
		if (profile.getOwnerUser().getId().equals(userId)) {
			return new ProfileAccessContext(profile, ProfileRole.OWNER);
		}

		ProfileShare acceptedShare = profileShareRepository
				.findByProfileIdAndSharedUserIdAndStatus(profileId, userId, ShareStatus.ACCEPTED)
				.orElseThrow(() -> new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED));

		return new ProfileAccessContext(
				profile,
				ProfileRole.fromShareRole(acceptedShare.getShareRole())
		);
	}

	/**
	 * 프로필 쓰기·수정 권한(EDITOR 이상: OWNER, CAREGIVER_EDITOR)을 검증한다.
	 */
	public ProfileAccessContext validateEditorOrAbove(Long profileId, Long userId) {
		ProfileAccessContext context = validateViewerOrAbove(profileId, userId);
		if (!context.myRole().canEdit()) {
			throw new BusinessException(ErrorCode.PROFILE_ACCESS_DENIED);
		}
		return context;
	}

	/**
	 * 프로필 소유자 전용 권한(OWNER)을 검증한다.
	 */
	public Profile validateOwner(Long profileId, Long userId) {
		Profile profile = findProfileOrThrow(profileId);
		if (!profile.getOwnerUser().getId().equals(userId)) {
			throw new BusinessException(ErrorCode.PROFILE_OWNER_ONLY);
		}
		return profile;
	}

	private Profile findProfileOrThrow(Long profileId) {
		return profileRepository.findWithOwnerById(profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PROFILE_NOT_FOUND));
	}

	/**
	 * 검증된 프로필 엔티티와 요청 회원의 역할을 함께 담는 컨텍스트 레코드.
	 */
	public record ProfileAccessContext(
			Profile profile,
			ProfileRole myRole
	) {
	}
}
