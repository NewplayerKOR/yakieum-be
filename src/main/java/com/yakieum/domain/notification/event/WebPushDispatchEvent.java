package com.yakieum.domain.notification.event;

import com.yakieum.domain.notification.dto.WebPushPayload;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 도메인 트랜잭션 커밋 이후(AFTER_COMMIT) 비동기 Web Push 발송 및 인앱 알림 이력 적재를 트리거하는 이벤트.
 */
public record WebPushDispatchEvent(
		List<Long> targetUserIds,
		WebPushPayload payload,
		OffsetDateTime referenceTime
) {

	public WebPushDispatchEvent {
		targetUserIds = targetUserIds != null
				? targetUserIds.stream().filter(Objects::nonNull).toList()
				: List.of();
	}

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

	public static WebPushDispatchEvent forUsers(
			Collection<Long> userIds,
			WebPushPayload payload
	) {
		return forUsers(userIds, payload, null);
	}
}
