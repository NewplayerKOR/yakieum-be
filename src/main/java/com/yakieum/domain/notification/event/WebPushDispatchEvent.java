package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.dto.WebPushPayload;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 도메인 트랜잭션 커밋 이후({@code AFTER_COMMIT}) 비동기 Web Push 발송과
 * 인앱 알림 이력 적재를 트리거하는 도메인 이벤트이다.
 *
 * @param targetUserIds 알림을 수신할 대상 회원 ID 목록({@code null} 요소는 제거된 불변 리스트로 정규화된다)
 * @param payload 브라우저 Web Push와 인앱 알림 이력에 공통 전달할 알림 페이로드
 * @param referenceTime 방해 금지 시간 판정에 사용할 기준 시각({@code null}이면 발송 시점의 {@code notificationClock} 시각을 사용한다)
 */
public record WebPushDispatchEvent(
		List<Long> targetUserIds,
		WebPushPayload payload,
		OffsetDateTime referenceTime
) {

	public WebPushDispatchEvent {
		// null 목록이나 null ID가 유입되어도 리스너 단계에서 안전하게 순회하도록 불변 리스트로 정규화한다.
		targetUserIds = targetUserIds != null
				? targetUserIds.stream().filter(Objects::nonNull).toList()
				: List.of();
	}

	/**
	 * 단일 회원을 대상으로 기준 시각을 포함한 발송 이벤트를 생성한다.
	 */
	public static WebPushDispatchEvent forUser(
			Long userId,
			WebPushPayload payload,
			OffsetDateTime referenceTime
	) {
		return new WebPushDispatchEvent(
				userId != null ? List.of(userId) : List.of(),
				payload,
				referenceTime
		);
	}

	/**
	 * 다수 회원을 대상으로 기준 시각을 포함한 발송 이벤트를 생성한다.
	 */
	public static WebPushDispatchEvent forUsers(
			Collection<Long> userIds,
			WebPushPayload payload,
			OffsetDateTime referenceTime
	) {
		return new WebPushDispatchEvent(
				userIds != null ? List.copyOf(userIds) : List.of(),
				payload,
				referenceTime
		);
	}

	/**
	 * 다수 회원을 대상으로 기준 시각을 생략한 발송 이벤트를 생성한다.
	 * 방해 금지 시간 판정 시점에는 발송 서비스의 현재 시각을 사용한다.
	 */
	public static WebPushDispatchEvent forUsers(
			Collection<Long> userIds,
			WebPushPayload payload
	) {
		return forUsers(userIds, payload, null);
	}
}
