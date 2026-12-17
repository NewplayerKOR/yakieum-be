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
 * PWA Web Push 단말 구독 등록(업서트), 해제 및 만료({@code HTTP 404/410}) 구독 일괄 비활성화를 담당하는 서비스이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PushSubscriptionService {

	private final PushSubscriptionRepository pushSubscriptionRepository;
	private final UserRepository userRepository;

	/**
	 * 회원의 Web Push 구독 정보를 등록하거나 동일 {@code endpoint}의 구독을 갱신·재활성화한다.
	 *
	 * <p>{@code endpoint}는 브라우저 단말당 전역 고유하므로 공용 기기에서 다른 계정이 로그인해
	 * 동일 {@code endpoint}를 재등록하면 기존 구독의 소유자를 현재 회원으로 이전하고 암호화 키를 갱신한다.
	 * 이를 통해 유니크 키 충돌과 이전 계정으로의 오발송을 함께 방지한다.
	 *
	 * @param userId 구독을 등록하는 인증 회원 ID
	 * @param request 브라우저 Push endpoint, {@code p256dh}, {@code auth}, {@code userAgent} 정보
	 * @return 저장 또는 갱신된 구독 응답
	 * @throws BusinessException 회원이 존재하지 않으면 {@link ErrorCode#USER_NOT_FOUND}를 발생시킨다.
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
	 * 본인 소유의 특정 {@code endpoint} 구독을 비활성화한다.
	 *
	 * <p>소유자 ID와 {@code endpoint}를 함께 조회해 타 사용자 구독 해제를 차단하며,
	 * 이미 비활성화되었거나 존재하지 않는 {@code endpoint}에 대해서는 예외 없이 멱등 처리한다.
	 *
	 * @param userId 구독을 해제하는 인증 회원 ID
	 * @param request 해제할 브라우저 Push {@code endpoint} 요청
	 */
	@Transactional
	public void unregisterSubscription(Long userId, PushSubscriptionDeleteRequest request) {
		pushSubscriptionRepository.findByUserIdAndEndpoint(userId, request.endpoint())
				.ifPresent(PushSubscription::deactivate);
	}

	/**
	 * 발송 결과 만료({@code HTTP 404/410 GONE})로 판별된 구독 ID 목록을
	 * 독립 트랜잭션({@code REQUIRES_NEW}) 벌크 {@code UPDATE}로 일괄 비활성화한다.
	 *
	 * <p>비동기 발송 스레드에서 외부 Push 호출 종료 후 실행되므로 상위 트랜잭션 상태와 무관하게
	 * 독립 커밋되도록 {@code REQUIRES_NEW}를 사용하며, 단건 순회 수정 대신 일괄 쿼리로 N+1을 방지한다.
	 *
	 * @param subscriptionIds 비활성화할 만료 구독 ID 컬렉션
	 * @return 실제로 비활성화된 구독 건수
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
