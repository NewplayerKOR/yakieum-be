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
 * 내 계정 정보 조회·수정, LOCAL 계정 비밀번호 변경, 회원 탈퇴(Hard Delete 및 FK·외부 리소스 정리) 비즈니스 로직을 처리한다.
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
	 *
	 * @param userId 인증된 회원 ID
	 * @return 회원 계정 응답 DTO
	 * @throws BusinessException 회원이 존재하지 않으면 {@code USER_NOT_FOUND} 예외를 발생시킨다
	 */
	public UserMeResponse getMe(Long userId) {
		User user = findUserById(userId);
		return UserMeResponse.from(user);
	}

	/**
	 * 현재 인증된 회원의 이름, 푸시 알림 설정, 타임존을 부분 수정한다.
	 *
	 * @param userId  인증된 회원 ID
	 * @param request 수정할 계정 정보 DTO({@code null} 필드는 기존 값을 유지한다)
	 * @return 갱신된 회원 계정 응답 DTO
	 * @throws BusinessException 회원이 존재하지 않으면 {@code USER_NOT_FOUND} 예외를 발생시킨다
	 */
	@Transactional
	public UserMeResponse updateMe(Long userId, UserUpdateRequest request) {
		User user = findUserById(userId);
		user.updateInfo(request.name(), request.pushEnabled(), request.timezone());
		return UserMeResponse.from(user);
	}

	/**
	 * LOCAL 계정 회원의 현재 비밀번호를 검증한 뒤 새 비밀번호(BCrypt)로 갱신하고 기존 세션을 일괄 무효화한다.
	 * 세션 무효화는 {@link RefreshTokenRevokeEvent}로 위임해 트랜잭션 커밋 완료({@code AFTER_COMMIT}) 이후에만 반영한다.
	 *
	 * @param userId  인증된 회원 ID
	 * @param request 현재 비밀번호와 새 비밀번호 DTO
	 * @throws BusinessException 소셜 전용 계정({@code USER_PASSWORD_CHANGE_NOT_ALLOWED}) 또는
	 *                           현재 비밀번호 불일치({@code USER_PASSWORD_MISMATCH}) 시 발생한다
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
	 * 회원 탈퇴(Hard Delete)를 수행하며 FK 무결성 정리, 타인 감사 이력 익명화, 커밋 후 R2 이미지 삭제 및 토큰 폐기를 처리한다.
	 * LOCAL 계정은 탈퇴 전 현재 비밀번호 재검증을 필수로 요구하며, 소셜 계정은 인증된 세션으로 탈퇴를 진행한다.
	 *
	 * @param userId  탈퇴할 인증 회원 ID
	 * @param request LOCAL 계정의 현재 비밀번호를 담은 요청 DTO(소셜 계정은 {@code null} 가능)
	 * @throws BusinessException 미존재 회원({@code USER_NOT_FOUND}) 또는 LOCAL 비밀번호 불일치({@code USER_PASSWORD_MISMATCH}) 시 발생한다
	 */
	@Transactional
	public void withdrawMe(Long userId, UserWithdrawRequest request) {
		User user = findUserById(userId);

		// 1단계(본인 확인): 비밀번호가 존재하는 LOCAL 계정에만 현재 비밀번호 재검증을 강제한다.
		if (user.getAuthProvider() == AuthProvider.LOCAL) {
			String currentPassword = request != null ? request.currentPassword() : null;
			if (currentPassword == null
					|| currentPassword.isBlank()
					|| user.getPasswordHash() == null
					|| !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
				throw new BusinessException(ErrorCode.USER_PASSWORD_MISMATCH);
			}
		}

		// 2단계(삭제 대상 R2 키 사전 수집): 프로필이 물리 삭제되기 전에 커밋 후 정리할 프로필 이미지 오브젝트 키를 확보한다.
		List<Profile> ownedProfiles = profileRepository.findByOwnerUserIdOrderByIdAsc(userId);
		List<String> profileImageKeys = ownedProfiles.stream()
				.map(Profile::getProfileImageKey)
				.filter(key -> key != null && !key.isBlank())
				.toList();

		// 3단계(타인 프로필 감사 이력 익명화): 탈퇴 회원이 보호자로 기록한 로그의 작성자 FK만 NULL로 해제해
		// users 삭제 시 FK 제약 위반을 방지하면서도 타인 프로필의 복약·리필·증상 기록 자체는 보존한다.
		intakeLogRepository.clearCheckedByUserId(userId);
		prnIntakeLogRepository.clearCheckedByUserId(userId);
		medicationRefillLogRepository.clearRecordedByUserId(userId);
		symptomLogRepository.clearRecordedByUserId(userId);

		// 4단계(소유 프로필 하위 도메인 연쇄 삭제): FK 참조 방향에 따라 리프 로그 -> 스케줄 -> 약품 -> 공유 -> 프로필 순으로 제거한다.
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

		// 5단계(회원 직접 귀속 데이터 및 계정 삭제): 공유받은 권한, 푸시 구독, 알림 로그를 정리한 뒤 회원 엔티티를 물리 삭제한다.
		profileShareRepository.deleteBySharedUserId(userId);
		pushSubscriptionRepository.deleteByUserId(userId);
		notificationLogRepository.deleteByRecipientUserId(userId);
		userRepository.deleteById(userId);

		// 6단계(커밋 후 외부 리소스 정리 이벤트 발행): DB 롤백 시 R2 선삭제나 세션 오차단을 막기 위해 AFTER_COMMIT 리스너로 위임한다.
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
