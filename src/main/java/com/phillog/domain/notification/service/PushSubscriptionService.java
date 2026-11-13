package com.phillog.domain.notification.service;

import com.phillog.domain.notification.dto.PushSubscriptionCreateRequest;
import com.phillog.domain.notification.dto.PushSubscriptionDeleteRequest;
import com.phillog.domain.notification.dto.PushSubscriptionResponse;
import com.phillog.domain.notification.entity.PushSubscription;
import com.phillog.domain.notification.repository.PushSubscriptionRepository;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * PWA Web Push 구독 등록 및 해제 서비스.
 */
@Service
@RequiredArgsConstructor
public class PushSubscriptionService {

	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final UserRepository userRepository;

	/**
	 * 회원의 Web Push 구독 정보를 등록하거나 동일 endpoint의 키를 갱신·재활성화한다.
	 */
	@Transactional
	public PushSubscriptionResponse registerSubscription(Long userId, PushSubscriptionCreateRequest request) {
		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		PushSubscription subscription = pushSubscriptionRepository.findByEndpoint(request.endpoint())
				.map(existing -> {
					existing.refresh(user, request.p256dh(), request.auth(), request.userAgent());
					return existing;
				})
				.orElseGet(() -> PushSubscription.builder()
						.user(user)
						.endpoint(request.endpoint())
						.p256dh(request.p256dh())
						.auth(request.auth())
						.userAgent(request.userAgent())
						.active(true)
						.build());

		PushSubscription saved = pushSubscriptionRepository.save(subscription);
		return PushSubscriptionResponse.from(saved);
	}

	/**
	 * 회원의 특정 endpoint 구독을 비활성화한다. (이미 해제되었거나 미존재 시 멱등 처리)
	 */
	@Transactional
	public void unregisterSubscription(Long userId, PushSubscriptionDeleteRequest request) {
		pushSubscriptionRepository.findByUserIdAndEndpoint(userId, request.endpoint())
				.ifPresent(PushSubscription::deactivate);
	}
}
