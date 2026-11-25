package com.yakieum.domain.notification.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.config.JpaConfig;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * PushSubscriptionRepository JPA 슬라이스 테스트.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaConfig.class)
@ActiveProfiles("test")
class PushSubscriptionRepositoryTest {

	@Autowired
	private PushSubscriptionRepository pushSubscriptionRepository;

	@Autowired
	private UserRepository userRepository;

	@Test
	@DisplayName("findActiveEnabledByUserIds는 active=true이고 user.pushEnabled=true인 구독만 반환한다")
	void findActiveEnabledByUserIdsFiltersInactiveAndDisabledUsers() {
		User enabledUser = userRepository.save(User.builder()
				.email("enabled@phillog.com")
				.passwordHash("hash")
				.name("알림활성")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(true)
				.build());
		User disabledUser = userRepository.save(User.builder()
				.email("disabled@phillog.com")
				.passwordHash("hash")
				.name("알림비활성")
				.authProvider(AuthProvider.LOCAL)
				.pushEnabled(false)
				.build());

		PushSubscription activeSub = pushSubscriptionRepository.save(PushSubscription.builder()
				.user(enabledUser)
				.endpoint("https://fcm.googleapis.com/fcm/send/active-1")
				.p256dh("p256dh-1")
				.auth("auth-1")
				.active(true)
				.build());
		pushSubscriptionRepository.save(PushSubscription.builder()
				.user(enabledUser)
				.endpoint("https://fcm.googleapis.com/fcm/send/inactive-2")
				.p256dh("p256dh-2")
				.auth("auth-2")
				.active(false)
				.build());
		pushSubscriptionRepository.save(PushSubscription.builder()
				.user(disabledUser)
				.endpoint("https://fcm.googleapis.com/fcm/send/disabled-user-3")
				.p256dh("p256dh-3")
				.auth("auth-3")
				.active(true)
				.build());

		List<PushSubscription> results = pushSubscriptionRepository.findActiveEnabledByUserIds(
				List.of(enabledUser.getId(), disabledUser.getId())
		);

		assertThat(results).hasSize(1);
		assertThat(results.getFirst().getId()).isEqualTo(activeSub.getId());
		assertThat(results.getFirst().getUser().getEmail()).isEqualTo("enabled@phillog.com");
	}
}
