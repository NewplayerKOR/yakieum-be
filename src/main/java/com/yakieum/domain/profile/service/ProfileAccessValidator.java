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
 * 다중 프로필의 RBAC 접근 권한(OWNER, CAREGIVER_EDITOR, VIEWER)을 일괄 검증하는 공통 관문 컴포넌트이다 (SRS.md 5.4절).
 *
 * <p>프로필 도메인뿐 아니라 약물, 스케줄, 복약 기록, 의약품 주의 경고, 증상, 진료 리포트 등
 * 프로필에 종속된 타 도메인 서비스가 진입 시점에 이 검증기를 호출하여 일관된 권한 정책을 강제한다.
 * <ul>
 *   <li>조회(Viewer 이상): OWNER, CAREGIVER_EDITOR, VIEWER 허용한다.</li>
 *   <li>쓰기·수정(Editor 이상): OWNER, CAREGIVER_EDITOR만 허용한다.</li>
 *   <li>소유자 전용(Owner): 프로필 삭제·공유 초대 관리 등은 OWNER만 허용한다.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileAccessValidator {

	private final ProfileRepository profileRepository;
	private final ProfileShareRepository profileShareRepository;

	/**
	 * 프로필 조회 권한(VIEWER 이상: OWNER, CAREGIVER_EDITOR, VIEWER)을 검증한다.
	 *
	 * @param profileId 접근 대상 프로필 ID
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @return 검증된 프로필 엔티티와 요청 회원의 역할을 담은 컨텍스트
	 * @throws BusinessException 프로필이 없으면 {@link ErrorCode#PROFILE_NOT_FOUND},
	 *                           소유자나 수락(ACCEPTED)된 보호자가 아니면 {@link ErrorCode#PROFILE_ACCESS_DENIED}를 발생시킨다.
	 */
	public ProfileAccessContext validateViewerOrAbove(Long profileId, Long userId) {
		Profile profile = findProfileOrThrow(profileId);
		// 소유자는 공유 테이블 조회 없이 즉시 OWNER 권한으로 통과시킨다.
		if (profile.getOwnerUser().getId().equals(userId)) {
			return new ProfileAccessContext(profile, ProfileRole.OWNER);
		}

		// 비소유자는 수락 완료(ACCEPTED)된 공유 레코드가 있을 때만 접근을 허용하며 PENDING/REVOKED 상태는 차단한다.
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
	 *
	 * @param profileId 수정 대상 프로필 ID
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @return 검증된 프로필 엔티티와 요청 회원의 역할을 담은 컨텍스트
	 * @throws BusinessException 프로필이 없거나 VIEWER 이하 권한이면 예외를 발생시킨다.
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
	 *
	 * <p>공유 보호자라도 수행할 수 없는 작업(프로필 삭제, 초대 코드 발급 등)에서 호출하며,
	 * 일반 접근 거부({@link ErrorCode#PROFILE_ACCESS_DENIED})와 구분해 {@link ErrorCode#PROFILE_OWNER_ONLY}를 반환한다.
	 *
	 * @param profileId 대상 프로필 ID
	 * @param userId 요청을 수행하는 인증 회원 ID
	 * @return 소유자 검증을 통과한 프로필 엔티티
	 * @throws BusinessException 프로필이 없으면 {@link ErrorCode#PROFILE_NOT_FOUND},
	 *                           소유자가 아니면 {@link ErrorCode#PROFILE_OWNER_ONLY}를 발생시킨다.
	 */
	public Profile validateOwner(Long profileId, Long userId) {
		Profile profile = findProfileOrThrow(profileId);
		if (!profile.getOwnerUser().getId().equals(userId)) {
			throw new BusinessException(ErrorCode.PROFILE_OWNER_ONLY);
		}
		return profile;
	}

	// open-in-view: false 환경에서 후속 소유자 ID 비교와 응답 DTO 변환 시 추가 쿼리가 발생하지 않도록 ownerUser를 함께 로딩한다.
	private Profile findProfileOrThrow(Long profileId) {
		return profileRepository.findWithOwnerById(profileId)
				.orElseThrow(() -> new BusinessException(ErrorCode.PROFILE_NOT_FOUND));
	}

	/**
	 * 권한 검증을 통과한 프로필 엔티티와 요청 회원의 최종 역할을 함께 전달하는 컨텍스트 레코드이다.
	 *
	 * <p>호출 측 서비스가 프로필을 중복 조회하지 않고 응답 DTO의 {@code myRole} 판별까지 재사용할 수 있도록 묶어 반환한다.
	 */
	public record ProfileAccessContext(
			Profile profile,
			ProfileRole myRole
	) {
	}
}
