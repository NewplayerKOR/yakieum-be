package com.yakieum.domain.user.service;

import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRefillLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.profile.repository.ProfileShareRepository;
import com.yakieum.domain.schedule.repository.IntakeScheduleRepository;
import com.yakieum.domain.symptom.repository.SymptomLogRepository;
import com.yakieum.domain.user.dto.UserMeResponse;
import com.yakieum.domain.user.dto.UserPasswordChangeRequest;
import com.yakieum.domain.user.dto.UserUpdateRequest;
import com.yakieum.domain.user.dto.UserWithdrawRequest;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.event.RefreshTokenRevokeEvent;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.storage.StorageObjectDeleteEvent;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 계정 정보 조회·수정, LOCAL 계정 비밀번호 변경 및 회원탈퇴(옵션 A: Hard Delete + FK 정리) 비즈니스 로직을 처리하는 서비스 (SRS.md 5.10절, API_SPEC.md 4.6~4.8절).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;
	private final ProfileShareRepository profileShareRepository;
	private final MedicationRepository medicationRepository;
	private final MedicationRefillLogRepository medicationRefillLogRepository;
	private final IntakeScheduleRepository intakeScheduleRepository;
	private final IntakeLogRepository intakeLogRepository;
	private final PrnIntakeLogRepository prnIntakeLogRepository;
	private final SymptomLogRepository symptomLogRepository;
	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final NotificationLogRepository notificationLogRepository;
	private final ApplicationEventPublisher applicationEventPublisher;
	private final PasswordEncoder passwordEncoder;

	/**
	 * 현재 인증된 회원의 계정 정보를 조회한다.
	 */
	public UserMeResponse getMe(Long userId) {
		User user = findUserById(userId);
		return UserMeResponse.from(user);
	}

	/**
	 * 현재 인증된 회원의 이름, 푸시 알림 설정, 타임존을 부분 수정한다.
	 */
	@Transactional
	public UserMeResponse updateMe(Long userId, UserUpdateRequest request) {
		User user = findUserById(userId);
		user.updateInfo(request.name(), request.pushEnabled(), request.timezone());
		return UserMeResponse.from(user);
	}

	/**
	 * LOCAL 계정 회원의 현재 비밀번호를 검증한 뒤 새 비밀번호(BCrypt)로 갱신하고 Redis Refresh Token을 폐기한다 (PATCH /api/v1/users/me/password).
	 */
	@Transactional
	public void changePassword(Long userId, UserPasswordChangeRequest request) {
		User user = findUserById(userId);

		if (user.getAuthProvider() != AuthProvider.LOCAL) {
			throw new BusinessException(ErrorCode.USER_PASSWORD_CHANGE_NOT_ALLOWED);
		}

		if (request == null
				|| request.currentPassword() == null
				|| request.currentPassword().isBlank()
				|| user.getPasswordHash() == null
				|| !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
			throw new BusinessException(ErrorCode.USER_PASSWORD_MISMATCH);
		}

		user.updatePasswordHash(passwordEncoder.encode(request.newPassword()));
		applicationEventPublisher.publishEvent(new RefreshTokenRevokeEvent(userId));
	}

	/**
	 * 회원탈퇴(옵션 A: Hard Delete + FK 정리)를 수행하고 Redis Refresh Token을 폐기한다 (DELETE /api/v1/users/me).
	 * 1) 타인 프로필의 IntakeLog.checkedByUser 참조를 NULL로 해제하여 복약 이력을 보존한다.
	 * 2) 탈퇴 회원이 소유한 모든 Profile 하위의 IntakeLog -> IntakeSchedule -> Medication -> ProfileShare -> Profile을 순차 삭제한다.
	 * 3) 탈퇴 회원이 공유받았던 ProfileShare, 본인의 PushSubscription, User 엔티티를 물리 삭제한다.
	 */
	@Transactional
	public void withdrawMe(Long userId, UserWithdrawRequest request) {
		User user = findUserById(userId);

		if (user.getAuthProvider() == AuthProvider.LOCAL) {
			String currentPassword = request != null ? request.currentPassword() : null;
			if (currentPassword == null
					|| currentPassword.isBlank()
					|| user.getPasswordHash() == null
					|| !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
				throw new BusinessException(ErrorCode.USER_PASSWORD_MISMATCH);
			}
		}

		List<Profile> ownedProfiles = profileRepository.findByOwnerUserIdOrderByIdAsc(userId);
		List<String> profileImageKeys = ownedProfiles.stream()
				.map(Profile::getProfileImageKey)
				.filter(key -> key != null && !key.isBlank())
				.toList();

		intakeLogRepository.clearCheckedByUserId(userId);
		prnIntakeLogRepository.clearCheckedByUserId(userId);
		medicationRefillLogRepository.clearRecordedByUserId(userId);
		symptomLogRepository.clearRecordedByUserId(userId);

		for (Profile ownedProfile : ownedProfiles) {
			Long ownedProfileId = ownedProfile.getId();
			symptomLogRepository.deleteByProfileId(ownedProfileId);
			prnIntakeLogRepository.deleteByProfileId(ownedProfileId);
			medicationRefillLogRepository.deleteByProfileId(ownedProfileId);
			intakeLogRepository.deleteByProfileId(ownedProfileId);
			intakeScheduleRepository.deleteByProfileId(ownedProfileId);
			medicationRepository.deleteByProfileId(ownedProfileId);
			profileShareRepository.deleteByProfileId(ownedProfileId);
			profileRepository.deleteById(ownedProfileId);
		}

		profileShareRepository.deleteBySharedUserId(userId);
		pushSubscriptionRepository.deleteByUserId(userId);
		notificationLogRepository.deleteByRecipientUserId(userId);
		userRepository.deleteById(userId);
		if (!profileImageKeys.isEmpty()) {
			applicationEventPublisher.publishEvent(StorageObjectDeleteEvent.ofAll(profileImageKeys));
		}
		applicationEventPublisher.publishEvent(new RefreshTokenRevokeEvent(userId));
	}

	private User findUserById(Long userId) {
		return userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}
}
