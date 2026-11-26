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
 * 다중 복용 대상자 프로필 CRUD 및 생활 시간대 슬롯 설정 비즈니스 로직을 담당하는 서비스.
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
	 * 현재 회원이 소유하거나 공유 수락(ACCEPTED)한 프로필 목록을 조회한다 (GET /api/v1/profiles).
	 */
	public List<ProfileSummaryResponse> getAccessibleProfiles(Long userId) {
		LocalDate today = LocalDate.now();
		List<Profile> ownedProfiles = profileRepository.findAllWithOwnerByOwnerUserIdOrderByIdAsc(userId);
		List<ProfileShare> acceptedShares = profileShareRepository
				.findAllWithProfileBySharedUserIdAndStatus(userId, ShareStatus.ACCEPTED);

		List<ProfileSummaryResponse> responses = new ArrayList<>(ownedProfiles.size() + acceptedShares.size());

		for (Profile owned : ownedProfiles) {
			boolean isShared = profileShareRepository.existsByProfileIdAndStatus(
					owned.getId(),
					ShareStatus.ACCEPTED
			);
			long activeMedicationCount = medicationRepository.countByProfileIdAndActiveTrue(owned.getId());
			responses.add(ProfileSummaryResponse.ofOwned(owned, isShared, activeMedicationCount, today));
		}

		for (ProfileShare share : acceptedShares) {
			Profile sharedProfile = share.getProfile();
			ProfileRole myRole = ProfileRole.fromShareRole(share.getShareRole());
			long activeMedicationCount = medicationRepository.countByProfileIdAndActiveTrue(sharedProfile.getId());
			responses.add(ProfileSummaryResponse.ofShared(sharedProfile, myRole, activeMedicationCount, today));
		}

		return responses;
	}

	/**
	 * 특정 프로필의 상세 정보와 슬롯 기준 시각을 조회한다 (GET /api/v1/profiles/{profileId}).
	 */
	public ProfileDetailResponse getProfileDetail(Long userId, Long profileId) {
		ProfileAccessContext context = profileAccessValidator.validateViewerOrAbove(profileId, userId);
		return ProfileDetailResponse.of(context.profile(), context.myRole(), LocalDate.now());
	}

	/**
	 * 특정 프로필의 기본 정보, 생활 슬롯 시각, 미복용 기준 시간을 부분 수정한다 (PATCH /api/v1/profiles/{profileId}).
	 */
	@Transactional
	public ProfileDetailResponse updateProfile(
			Long userId,
			Long profileId,
			ProfileUpdateRequest request
	) {
		ProfileAccessContext context = profileAccessValidator.validateEditorOrAbove(profileId, userId);
		Profile profile = context.profile();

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

		if (hasScheduleTimingChange(request)) {
			publishDueCacheInvalidation("profile-timing-update");
		}

		return ProfileDetailResponse.of(profile, context.myRole(), LocalDate.now());
	}

	/**
	 * 특정 프로필을 삭제한다 (DELETE /api/v1/profiles/{profileId}).
	 * 소유자(OWNER)만 수행할 수 있으며, 기본 본인(SELF) 프로필은 삭제할 수 없다.
	 */
	@Transactional
	public void deleteProfile(Long userId, Long profileId) {
		Profile profile = profileAccessValidator.validateOwner(profileId, userId);
		if (profile.getRelationship() == RelationshipType.SELF) {
			throw new BusinessException(ErrorCode.PROFILE_SELF_DELETE_FORBIDDEN);
		}

		String imageKeyToDelete = profile.getProfileImageKey();

		intakeLogRepository.deleteByProfileId(profileId);
		intakeScheduleRepository.deleteByProfileId(profileId);
		medicationRepository.deleteByProfileId(profileId);
		profileShareRepository.deleteByProfileId(profileId);
		profileRepository.delete(profile);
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

	private void publishDueCacheInvalidation(String reason) {
		if (applicationEventPublisher != null) {
			applicationEventPublisher.publishEvent(SchedulerDueCacheInvalidationEvent.of(reason));
		}
	}
}
