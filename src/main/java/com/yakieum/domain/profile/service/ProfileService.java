package com.yakieum.domain.profile.service;

import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.event.SchedulerDueCacheInvalidationEvent;
import com.yakieum.domain.profile.dto.ProfileCreateRequest;
import com.yakieum.domain.profile.dto.ProfileDetailResponse;
import com.yakieum.domain.profile.dto.ProfileSummaryResponse;
import com.yakieum.domain.profile.dto.ProfileUpdateRequest;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.profile.service.ProfileAccessValidator.ProfileAccessContext;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.storage.StorageObjectDeleteEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다중 복용 대상자 프로필 CRUD, 생활 시간대 슬롯 설정 및 연관 자원 연쇄 정리를 담당하는 서비스이다.
 *
 * <p>소유 프로필과 공유 수락(ACCEPTED) 프로필을 통합 조회하며, 본인(SELF) 프로필 보호 제약,
 * 프로필 삭제 시 하위 도메인 데이터와 R2 아바타 이미지 정리, 스케줄러 Smart Gate 캐시 무효화를 조율한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileService {

	private final ProfileRepository profileRepository;
	private final ProfileShareRepository profileShareRepository;
	private final UserRepository userRepository;
	private final MedicationRepository medicationRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final ProfileAccessValidator profileAccessValidator;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 복용 대상자 프로필을 추가 생성한다 (POST /api/v1/profiles).
	 *
	 * <p>생활 시간대 슬롯과 미복용 유예 시간이 요청에서 생략되면 {@link Profile} 생성자에서 도메인 기본값으로 보정한다.
	 *
	 * @param userId 프로필을 생성하는 인증 회원 ID
	 * @param request 프로필 생성 요청 정보
	 * @return 생성된 프로필의 상세 응답(소유자 역할 OWNER 포함)
	 * @throws BusinessException 회원이 존재하지 않으면 {@link ErrorCode#USER_NOT_FOUND}를 발생시킨다.
	 */
	@Transactional
	public ProfileDetailResponse createProfile(Long userId, ProfileCreateRequest request) {
		User ownerUser = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		Profile profile = Profile.builder()
				.ownerUser(ownerUser)
				.name(request.name().trim())
				.relationship(request.relationship())
				.birthDate(request.birthDate())
				.gender(request.gender())
				.pregnantOrNursing(request.pregnantOrNursing())
				.allergyMemo(request.allergyMemo())
				.morningSlotTime(request.morningSlotTime())
				.lunchSlotTime(request.lunchSlotTime())
				.dinnerSlotTime(request.dinnerSlotTime())
				.bedtimeSlotTime(request.bedtimeSlotTime())
				.missedThresholdMinutes(request.missedThresholdMinutes())
				.build();

		Profile savedProfile = profileRepository.save(profile);
		return ProfileDetailResponse.of(savedProfile, ProfileRole.OWNER, LocalDate.now());
	}

	/**
	 * 현재 회원이 소유하거나 공유 수락(ACCEPTED)한 프로필 목록을 통합 조회한다 (GET /api/v1/profiles).
	 *
	 * <p>내 소유 프로필을 ID 오름차순으로 먼저 배치하고, 이어서 공유 수락한 타인 프로필 목록을 결합해 반환한다.
	 *
	 * @param userId 조회를 요청한 인증 회원 ID
	 * @return 접근 가능한 프로필 요약 목록
	 */
	public List<ProfileSummaryResponse> getAccessibleProfiles(Long userId) {
		LocalDate today = LocalDate.now();
		List<Profile> ownedProfiles = profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(userId);
		List<ProfileShare> acceptedShares = profileShareRepository
				.findAllWithProfileBySharedUserIdAndStatus(userId, ShareStatus.ACCEPTED);

		List<ProfileSummaryResponse> responses = new ArrayList<>(ownedProfiles.size() + acceptedShares.size());

		// 1단계: 내 소유 프로필마다 공유 활성 여부와 복용 중인 약물 수를 집계한다.
		for (Profile owned : ownedProfiles) {
			boolean isShared = profileShareRepository.existsByProfileIdAndStatus(
					owned.getId(),
					ShareStatus.ACCEPTED
			);
			long activeMedicationCount = medicationRepository.countByProfileIdAndActiveTrue(owned.getId());
			responses.add(ProfileSummaryResponse.ofOwned(owned, isShared, activeMedicationCount, today));
		}

		// 2단계: 공유 수락(ACCEPTED)된 타인 프로필의 부여 역할과 복용 중인 약물 수를 집계한다.
		for (ProfileShare share : acceptedShares) {
			Profile sharedProfile = share.getProfile();
			ProfileRole myRole = ProfileRole.fromShareRole(share.getShareRole());
			long activeMedicationCount = medicationRepository.countByProfileIdAndActiveTrue(sharedProfile.getId());
			responses.add(ProfileSummaryResponse.ofShared(sharedProfile, myRole, activeMedicationCount, today));
		}

		return responses;
	}

	/**
	 * 특정 프로필의 상세 정보와 생활 슬롯 기준 시각을 조회한다 (GET /api/v1/profiles/{profileId}).
	 *
	 * @param userId 조회를 요청한 인증 회원 ID
	 * @param profileId 조회 대상 프로필 ID
	 * @return 프로필 상세 응답(만 나이, 연령대 주의 대상, 요청 회원 역할 포함)
	 * @throws BusinessException 프로필이 없거나 VIEWER 이상 권한이 없으면 예외를 발생시킨다.
	 */
	public ProfileDetailResponse getProfileDetail(Long userId, Long profileId) {
		ProfileAccessContext context = profileAccessValidator.validateViewerOrAbove(profileId, userId);
		return ProfileDetailResponse.of(context.profile(), context.myRole(), LocalDate.now());
	}

	/**
	 * 특정 프로필의 기본 정보, 생활 슬롯 시각, 미복용 기준 시간을 부분 수정한다 (PATCH /api/v1/profiles/{profileId}).
	 *
	 * <p>EDITOR 이상(OWNER, CAREGIVER_EDITOR)만 호출할 수 있으며, 본인(SELF) 프로필의 관계 유형 변경은 차단한다.
	 * 생활 슬롯 시각이나 미복용 유예 시간이 바뀌면 스케줄러 Smart Gate 캐시를 무효화하는 이벤트를 발행한다.
	 *
	 * @param userId 수정을 요청한 인증 회원 ID
	 * @param profileId 수정 대상 프로필 ID
	 * @param request 부분 수정 요청 정보(null 필드는 기존 값 유지)
	 * @return 수정 완료된 프로필 상세 응답
	 * @throws BusinessException 권한이 부족하거나 SELF 프로필의 관계를 변경하려 하면 예외를 발생시킨다.
	 */
	@Transactional
	public ProfileDetailResponse updateProfile(
			Long userId,
			Long profileId,
			ProfileUpdateRequest request
	) {
		ProfileAccessContext context = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		Profile profile = context.profile();

		// 기본 본인(SELF) 프로필의 관계를 다른 값으로 바꿔 삭제 보호 제약을 우회하는 시도를 차단한다.
		if (profile.getRelationship() == RelationshipType.SELF
				&& request.relationship() != null
				&& request.relationship() != RelationshipType.SELF) {
			throw new BusinessException(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN);
		}

		String trimmedName = request.name() != null ? request.name().trim() : null;
		profile.updateProfile(
				trimmedName,
				request.relationship(),
				request.birthDate(),
				request.gender(),
				request.pregnantOrNursing(),
				request.allergyMemo(),
				request.morningSlotTime(),
				request.lunchSlotTime(),
				request.dinnerSlotTime(),
				request.bedtimeSlotTime(),
				request.missedThresholdMinutes()
		);

		// 슬롯 시각 또는 미복용 기준 시간이 바뀌면 예정 알림 시각이 달라지므로 커밋 후 스케줄러 캐시를 무효화한다.
		if (hasScheduleTimingChange(request)) {
			publishDueCacheInvalidation("profile-timing-update");
		}

		return ProfileDetailResponse.of(profile, context.myRole(), LocalDate.now());
	}

	/**
	 * 특정 프로필과 연관된 하위 복약·공유 데이터를 연쇄 삭제한다 (DELETE /api/v1/profiles/{profileId}).
	 *
	 * <p>소유자(OWNER)만 수행할 수 있으며, 기본 본인(SELF) 프로필은 삭제할 수 없다.
	 * 등록된 R2 아바타 이미지 정리와 스케줄러 캐시 무효화는 DB 커밋 완료(AFTER_COMMIT) 이후 이벤트로 위임한다.
	 *
	 * @param userId 삭제를 요청한 인증 회원 ID
	 * @param profileId 삭제 대상 프로필 ID
	 * @throws BusinessException 소유자가 아니거나 SELF 프로필 삭제를 시도하면 예외를 발생시킨다.
	 */
	@Transactional
	public void deleteProfile(Long userId, Long profileId) {
		Profile profile = profileAccessValidator.validateOwner(profileId, userId);
		if (profile.getRelationship() == RelationshipType.SELF) {
			throw new BusinessException(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN);
		}

		// 엔티티 삭제 전에 기존 아바타 R2 오브젝트 키를 확보해 커밋 후 정리 이벤트에 전달한다.
		String imageKeyToDelete = profile.getProfileImageKey();

		// 외래 키 참조 무결성을 유지하기 위해 자식 테이블(복약 기록 → 스케줄 → 약물 → 공유) 순서로 먼저 삭제한다.
		intakeLogRepository.deleteByProfileId(profileId);
		intakeScheduleRepository.deleteByProfileId(profileId);
		medicationRepository.deleteByProfileId(profileId);
		profileShareRepository.deleteByProfileId(profileId);
		profileRepository.delete(profile);

		// DB 삭제 트랜잭션이 롤백될 때 기존 아바타가 조기 삭제되지 않도록 AFTER_COMMIT 이벤트로 R2 정리를 위임한다.
		if (imageKeyToDelete != null && !imageKeyToDelete.isBlank() && applicationEventPublisher != null) {
			applicationEventPublisher.publishEvent(StorageObjectDeleteEvent.ofSingle(imageKeyToDelete));
		}
		publishDueCacheInvalidation("profile-delete");
	}

	private boolean hasScheduleTimingChange(ProfileUpdateRequest request) {
		return request.morningSlotTime() != null
				|| request.lunchSlotTime() != null
				|| request.dinnerSlotTime() != null
				|| request.bedtimeSlotTime() != null
				|| request.missedThresholdMinutes() != null;
	}

	// 이벤트 퍼블리셔가 주입되지 않은 경량 단위 테스트 환경에서도 안전하게 동작하도록 null 검사를 둔다.
	private void publishDueCacheInvalidation(String reason) {
		if (applicationEventPublisher != null) {
			applicationEventPublisher.publishEvent(SchedulerDueCacheInvalidationEvent.of(reason));
		}
	}
}
