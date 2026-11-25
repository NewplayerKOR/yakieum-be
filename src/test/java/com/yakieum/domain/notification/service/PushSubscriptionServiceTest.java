package com.yakieum.domain.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.notification.dto.PushSubscriptionCreateRequest;
import com.yakieum.domain.notification.dto.PushSubscriptionDeleteRequest;
import com.yakieum.domain.notification.dto.PushSubscriptionResponse;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PushSubscriptionService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class PushSubscriptionServiceTest {

	@Mock
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Mock
	private UserRepository userRepository;

	@InjectMocks
	private PushSubscriptionService pushSubscriptionService;

	@Test
	@DisplayName("신규 endpoint로 구독 등록 시 PushSubscription을 생성하고 활성 상태를 반환한다")
	void registerNewSubscription() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		PushSubscriptionCreateRequest request = new PushSubscriptionCreateRequest(
				"https://fcm.googleapis.com/fcm/send/token-1",
				"p256dh-key",
				"auth-key",
				"Mozilla/5.0"
		);

		when(userRepository.findById(1L)).thenReturn(Optional.of(user));
		when(pushSubscriptionRepository.findByEndpoint(request.endpoint())).thenReturn(Optional.empty());
		when(pushSubscriptionRepository.save(any(PushSubscription.class))).thenAnswer(invocation -> {
			PushSubscription saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 701L);
			return saved;
		});

		PushSubscriptionResponse response = pushSubscriptionService.registerSubscription(1L, request);

		assertThat(response.subscriptionId()).isEqualTo(701L);
		assertThat(response.endpoint()).isEqualTo("https://fcm.googleapis.com/fcm/send/token-1");
		assertThat(response.active()).isTrue();
	}

	@Test
	@DisplayName("비활성화된 동일 endpoint로 재구독 시 소유자와 키를 갱신하고 재활성화한다")
	void registerExistingEndpointRefreshesAndReactivates() {
		User oldUser = User.builder().email("old@phillog.com").name("이전").authProvider(AuthProvider.LOCAL).build();
		ReflectionTestUtils.setField(oldUser, "id", 1L);
		User newUser = User.builder().email("new@phillog.com").name("신규").authProvider(AuthProvider.LOCAL).build();
		ReflectionTestUtils.setField(newUser, "id", 2L);

		PushSubscription existing = PushSubscription.builder()
				.user(oldUser)
				.endpoint("https://fcm.googleapis.com/fcm/send/token-1")
				.p256dh("old-p256dh")
				.auth("old-auth")
				.active(false)
				.build();
		ReflectionTestUtils.setField(existing, "id", 701L);

		PushSubscriptionCreateRequest request = new PushSubscriptionCreateRequest(
				"https://fcm.googleapis.com/fcm/send/token-1",
				"new-p256dh",
				"new-auth",
				"Safari/18.0"
		);

		when(userRepository.findById(2L)).thenReturn(Optional.of(newUser));
		when(pushSubscriptionRepository.findByEndpoint(request.endpoint())).thenReturn(Optional.of(existing));
		when(pushSubscriptionRepository.save(existing)).thenReturn(existing);

		PushSubscriptionResponse response = pushSubscriptionService.registerSubscription(2L, request);

		assertThat(response.subscriptionId()).isEqualTo(701L);
		assertThat(response.active()).isTrue();
		assertThat(existing.getUser()).isEqualTo(newUser);
		assertThat(existing.getP256dh()).isEqualTo("new-p256dh");
		assertThat(existing.getAuth()).isEqualTo("new-auth");
	}

	@Test
	@DisplayName("존재하지 않는 회원이 구독 등록을 요청하면 USER_NOT_FOUND 예외를 던진다")
	void registerSubscriptionThrowsWhenUserNotFound() {
		when(userRepository.findById(999L)).thenReturn(Optional.empty());

		PushSubscriptionCreateRequest request = new PushSubscriptionCreateRequest(
				"https://fcm.googleapis.com/fcm/send/token-1",
				"p256dh",
				"auth",
				null
		);

		assertThatThrownBy(() -> pushSubscriptionService.registerSubscription(999L, request))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.USER_NOT_FOUND);
	}

	@Test
	@DisplayName("구독 해제 시 해당 회원의 endpoint를 비활성화하고 미존재 endpoint도 멱등하게 처리한다")
	void unregisterSubscriptionDeactivatesOrIgnoresMissing() {
		User user = User.builder().email("user@phillog.com").name("홍길동").authProvider(AuthProvider.LOCAL).build();
		PushSubscription subscription = PushSubscription.builder()
				.user(user)
				.endpoint("https://fcm.googleapis.com/fcm/send/token-1")
				.p256dh("p256dh")
				.auth("auth")
				.active(true)
				.build();

		when(pushSubscriptionRepository.findByUserIdAndEndpoint(1L, "https://fcm.googleapis.com/fcm/send/token-1"))
				.thenReturn(Optional.of(subscription));
		when(pushSubscriptionRepository.findByUserIdAndEndpoint(1L, "https://fcm.googleapis.com/fcm/send/missing"))
				.thenReturn(Optional.empty());

		pushSubscriptionService.unregisterSubscription(
				1L,
				new PushSubscriptionDeleteRequest("https://fcm.googleapis.com/fcm/send/token-1")
		);
		pushSubscriptionService.unregisterSubscription(
				1L,
				new PushSubscriptionDeleteRequest("https://fcm.googleapis.com/fcm/send/missing")
		);

		assertThat(subscription.isActive()).isFalse();
		verify(pushSubscriptionRepository).findByUserIdAndEndpoint(1L, "https://fcm.googleapis.com/fcm/send/missing");
	}
}
