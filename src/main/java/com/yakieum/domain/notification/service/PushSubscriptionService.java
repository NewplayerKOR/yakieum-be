package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.PushSubscriptionCreateRequest;
import com.yakieum.domain.notification.dto.PushSubscriptionDeleteRequest;
import com.yakieum.domain.notification.dto.PushSubscriptionResponse;
import com.yakieum.domain.notification.entity.PushSubscription;
import com.yakieum.domain.notification.repository.PushSubscriptionRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * PWA Web Push 구독 등록, 해제 및 만료(410 GONE) 구독 일괄 비활성화 서비스.
 */
@Slf4j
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

	/**
	 * 발송 결과 410 GONE으로 확인된 만료 구독 ID 목록을 독립 트랜잭션(REQUIRES_NEW) 벌크 UPDATE로 일괄 비활성화한다.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public int deactivateSubscriptionsByIds(Collection<Long> subscriptionIds) {
		if (subscriptionIds == null || subscriptionIds.isEmpty()) {
			return 0;
		}
		int updatedCount = pushSubscriptionRepository.deactivateByIdIn(
				subscriptionIds,
				OffsetDateTime.now()
		);
		if (updatedCount > 0) {
			log.info("만료된 Push 구독 {}건을 일괄 비활성화했습니다.", updatedCount);
		}
		return updatedCount;
	}
}
