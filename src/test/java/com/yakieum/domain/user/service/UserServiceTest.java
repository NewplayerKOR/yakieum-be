package com.yakieum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.intake.repository.IntakeLogRepository;
import com.yakieum.domain.intake.repository.PrnIntakeLogRepository;
import com.yakieum.domain.medication.repository.MedicationRefillLogRepository;
import com.yakieum.domain.medication.repository.MedicationRepository;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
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
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * UserService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private ProfileShareRepository profileShareRepository;

	@Mock
	private MedicationRepository medicationRepository;

	@Mock
	private MedicationRefillLogRepository medicationRefillLogRepository;

	@Mock
	private IntakeScheduleRepository intakeScheduleRepository;

	@Mock
	private IntakeLogRepository intakeLogRepository;

	@Mock
	private PrnIntakeLogRepository prnIntakeLogRepository;

	@Mock
	private SymptomLogRepository symptomLogRepository;

	@Mock
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Mock
	private NotificationLogRepository notificationLogRepository;

	@Mock
	private ApplicationEventPublisher applicationEventPublisher;

	@Mock
	private PasswordEncoder passwordEncoder;

	private UserService userService;

	@BeforeEach
	void setUp() {
		this.userService = new UserService(
				userRepository,
				profileRepository,
				profileShareRepository,
				medicationRepository,
				medicationRefillLogRepository,
				intakeScheduleRepository,
				intakeLogRepository,
				prnIntakeLogRepository,
				symptomLogRepository,
				pushSubscriptionRepository,
				notificationLogRepository,
				applicationEventPublisher,
				passwordEncoder
		);
	}

	@Test
	@DisplayName("내 계정 정보 조회 시 User 엔티티 정보를 UserMeResponse로 변환하여 반환한다")
	void getMeSuccess() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		UserMeResponse response = userService.getMe(1L);

		assertThat(response.userId()).isEqualTo(1L);
		assertThat(response.email()).isEqualTo("user@phillog.com");
		assertThat(response.name()).isEqualTo("홍길동");
		assertThat(response.authProvider()).isEqualTo(AuthProvider.LOCAL);
		assertThat(response.pushEnabled()).isTrue();
		assertThat(response.timezone()).isEqualTo("Asia/Seoul");
	}

	@Test
	@DisplayName("내 계정 정보 부분 수정 요청 시 지정한 필드만 업데이트하여 반환한다")
	void updateMeSuccess() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.timezone("Asia/Seoul")
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		UserMeResponse updated = userService.updateMe(
				1L,
				new UserUpdateRequest("홍길동(보호자)", false, "Asia/Tokyo")
		);

		assertThat(updated.name()).isEqualTo("홍길동(보호자)");
		assertThat(updated.pushEnabled()).isFalse();
		assertThat(updated.timezone()).isEqualTo("Asia/Tokyo");
	}

	@Test
	@DisplayName("존재하지 않는 회원 ID 조회 시 USER_NOT_FOUND(404) 예외가 발생한다")
	void getMeWhenUserNotFoundThrowsException() {
		when(userRepository.findById(999L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> userService.getMe(999L))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_NOT_FOUND);
	}

	@Test
	@DisplayName("LOCAL 계정 비밀번호 변경 시 현재 비밀번호가 일치하면 새 해시로 갱신하고 Redis Refresh Token을 폐기한다")
	void changePasswordSuccessForLocalUser() {
		User user = User.builder()
				.email("user@phillog.com")
				.passwordHash("encoded-old-pw")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(passwordEncoder.matches("OldPassword123!", "encoded-old-pw")).thenReturn(true);
		when(passwordEncoder.encode("NewPassword456!")).thenReturn("encoded-new-pw");

		userService.changePassword(
				1L,
				new UserPasswordChangeRequest("OldPassword123!", "NewPassword456!")
		);

		assertThat(user.getPasswordHash()).isEqualTo("encoded-new-pw");
		verify(applicationEventPublisher).publishEvent(new RefreshTokenRevokeEvent(1L));
	}

	@Test
	@DisplayName("소셜 계정(KAKAO/GOOGLE)이 비밀번호 변경 요청 시 USER_PASSWORD_CHANGE_NOT_ALLOWED 예외가 발생한다")
	void changePasswordForSocialUserThrowsNotAllowed() {
		User kakaoUser = User.builder()
				.email("kakao@phillog.com")
				.name("김카카오")
				.authProvider(AuthProvider.KAKAO)
				.providerId("kakao-100")
				.build();
		ReflectionTestUtils.setField(kakaoUser, "id", 2L);

		when(userRepository.findById(2L)).thenReturn(Optional.of(kakaoUser));

		assertThatThrownBy(() -> userService.changePassword(
				2L,
				new UserPasswordChangeRequest("AnyPassword123!", "NewPassword456!")
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_PASSWORD_CHANGE_NOT_ALLOWED);

		verify(applicationEventPublisher, never()).publishEvent(any());
	}

	@Test
	@DisplayName("비밀번호 변경 시 현재 비밀번호가 일치하지 않으면 USER_PASSWORD_MISMATCH 예외가 발생한다")
	void changePasswordMismatchThrowsException() {
		User user = User.builder()
				.email("user@phillog.com")
				.passwordHash("encoded-old-pw")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(passwordEncoder.matches("WrongPassword!", "encoded-old-pw")).thenReturn(false);

		assertThatThrownBy(() -> userService.changePassword(
				1L,
				new UserPasswordChangeRequest("WrongPassword!", "NewPassword456!")
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_PASSWORD_MISMATCH);

		assertThat(user.getPasswordHash()).isEqualTo("encoded-old-pw");
		verify(applicationEventPublisher, never()).publishEvent(any());
	}

	@Test
	@DisplayName("회원탈퇴(옵션 A) 시 타인 프로필 checkedByUser 해제 -> 소유 프로필 하위 삭제 -> 공유·구독·회원 삭제 및 Redis 토큰 폐기를 순서대로 수행한다")
	void withdrawMeDeletesOwnedDataUnlinksCheckedByUserAndRevokesToken() {
		User user = User.builder()
				.email("user@phillog.com")
				.passwordHash("encoded-pw")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		Profile selfProfile = Profile.builder()
				.ownerUser(user)
				.name("홍길동")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(selfProfile, "id", 10L);

		Profile motherProfile = Profile.builder()
				.ownerUser(user)
				.name("어머니")
				.relationship(RelationshipType.PARENT)
				.build();
		ReflectionTestUtils.setField(motherProfile, "id", 11L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(passwordEncoder.matches("Password123!", "encoded-pw")).thenReturn(true);
		when(profileRepository.findByOwnerUserIdOrderByIdAsc(1L))
				.thenReturn(List.of(selfProfile, motherProfile));

		userService.withdrawMe(1L, new UserWithdrawRequest("Password123!"));

		InOrder inOrder = inOrder(
				intakeLogRepository,
				intakeScheduleRepository,
				medicationRepository,
				profileShareRepository,
				profileRepository,
				pushSubscriptionRepository,
				notificationLogRepository,
				userRepository,
				applicationEventPublisher
		);

		inOrder.verify(intakeLogRepository).clearCheckedByUserId(1L);

		inOrder.verify(intakeLogRepository).deleteByProfileId(10L);
		inOrder.verify(intakeScheduleRepository).deleteByProfileId(10L);
		inOrder.verify(medicationRepository).deleteByProfileId(10L);
		inOrder.verify(profileShareRepository).deleteByProfileId(10L);
		inOrder.verify(profileRepository).deleteById(10L);

		inOrder.verify(intakeLogRepository).deleteByProfileId(11L);
		inOrder.verify(intakeScheduleRepository).deleteByProfileId(11L);
		inOrder.verify(medicationRepository).deleteByProfileId(11L);
		inOrder.verify(profileShareRepository).deleteByProfileId(11L);
		inOrder.verify(profileRepository).deleteById(11L);

		inOrder.verify(profileShareRepository).deleteBySharedUserId(1L);
		inOrder.verify(pushSubscriptionRepository).deleteByUserId(1L);
		inOrder.verify(notificationLogRepository).deleteByRecipientUserId(1L);
		inOrder.verify(userRepository).deleteById(1L);
		inOrder.verify(applicationEventPublisher).publishEvent(new RefreshTokenRevokeEvent(1L));
	}

	@Test
	@DisplayName("LOCAL 계정 회원탈퇴 시 비밀번호가 누락되거나 불일치하면 USER_PASSWORD_MISMATCH 예외가 발생하고 삭제가 수행되지 않는다")
	void withdrawMeLocalUserWithoutValidPasswordThrowsMismatch() {
		User user = User.builder()
				.email("user@phillog.com")
				.passwordHash("encoded-pw")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> userService.withdrawMe(1L, null))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_PASSWORD_MISMATCH);

		verify(userRepository, never()).deleteById(any());
		verify(applicationEventPublisher, never()).publishEvent(any());
	}

	@Test
	@DisplayName("소셜 계정 회원탈퇴 시 비밀번호 요청 바디 없이도 정상 탈퇴된다")
	void withdrawMeSocialUserWithoutPasswordSucceeds() {
		User socialUser = User.builder()
				.email("google@phillog.com")
				.name("이구글")
				.authProvider(AuthProvider.GOOGLE)
				.providerId("google-200")
				.build();
		ReflectionTestUtils.setField(socialUser, "id", 3L);

		when(userRepository.findById(3L)).thenReturn(Optional.of(socialUser));
		when(profileRepository.findByOwnerUserIdOrderByIdAsc(3L)).thenReturn(List.of());

		userService.withdrawMe(3L, null);

		verify(intakeLogRepository).clearCheckedByUserId(3L);
		verify(profileShareRepository).deleteBySharedUserId(3L);
		verify(pushSubscriptionRepository).deleteByUserId(3L);
		verify(notificationLogRepository).deleteByRecipientUserId(3L);
		verify(userRepository).deleteById(3L);
		verify(applicationEventPublisher).publishEvent(new RefreshTokenRevokeEvent(3L));
	}
}
