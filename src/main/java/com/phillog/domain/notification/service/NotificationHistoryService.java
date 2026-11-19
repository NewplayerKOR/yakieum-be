package com.phillog.domain.notification.service;

import com.phillog.domain.notification.dto.NotificationHistoryResponse;
import com.phillog.domain.notification.dto.NotificationLogResponse;
import com.phillog.domain.notification.dto.NotificationReadAllResponse;
import com.phillog.domain.notification.dto.NotificationReadResponse;
import com.phillog.domain.notification.dto.WebPushPayload;
import com.phillog.domain.notification.entity.NotificationLog;
import com.phillog.domain.notification.entity.NotificationType;
import com.phillog.domain.notification.repository.NotificationLogRepository;
import com.phillog.domain.user.entity.User;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 인앱 알림 이력함 적재·조회·읽음 처리 및 30일 보관 주기 정리 서비스 (SRS.md 5.11절 F6, API_SPEC.md 10.7~10.9절).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationHistoryService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 50;
	private static final int RETENTION_DAYS = 30;
	private static final TypeReference<Map<String, Object>> PAYLOAD_MAP_TYPE = new TypeReference<>() {};

	private final NotificationLogRepository notificationLogRepository;
	private final JsonMapper jsonMapper;

	@Qualifier("notificationClock")
	private final Clock notificationClock;

	/**
	 * 알림 수신 대상 사용자들의 인앱 알림 이력을 독립 트랜잭션(REQUIRES_NEW)으로 일괄 적재한다.
	 * AFTER_COMMIT 이벤트 리스너에서 호출되더라도 완료된 이전 트랜잭션에 참여하지 않고 안전하게 커밋된다.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public List<NotificationLog> recordNotifications(
			Collection<User> recipients,
			NotificationType notificationType,
			WebPushPayload payload
	) {
		if (recipients == null || recipients.isEmpty() || notificationType == null || payload == null) {
			return List.of();
		}

		Long profileId = extractProfileId(payload.data());
		String payloadJson = serializePayload(payload.data());
		String title = payload.title() != null ? payload.title() : "";
		String body = payload.body() != null ? payload.body() : "";

		List<NotificationLog> logs = recipients.stream()
				.map(recipient -> NotificationLog.builder()
						.recipientUser(recipient)
						.profileId(profileId)
						.notificationType(notificationType)
						.title(title)
						.body(body)
						.url(payload.url())
						.payloadJson(payloadJson)
						.read(false)
						.build())
				.toList();

		return notificationLogRepository.saveAll(logs);
	}

	/**
	 * 인증 사용자의 인앱 알림 이력함을 최신순으로 페이지네이션 조회하고 전체 미읽음 건수를 함께 반환한다.
	 */
	public NotificationHistoryResponse getNotifications(Long userId, boolean unreadOnly, int page, int size) {
		int safePage = Math.max(0, page);
		int safeSize = normalizePageSize(size);
		Pageable pageable = PageRequest.of(safePage, safeSize);

		Page<NotificationLog> logPage = unreadOnly
				? notificationLogRepository.findByRecipientUserIdAndReadFalseOrderByCreatedAtDescIdDesc(userId, pageable)
				: notificationLogRepository.findByRecipientUserIdOrderByCreatedAtDescIdDesc(userId, pageable);

		Page<NotificationLogResponse> responsePage = logPage.map(this::toResponse);
		long unreadCount = notificationLogRepository.countByRecipientUserIdAndReadFalse(userId);

		return new NotificationHistoryResponse(unreadCount, PageResponse.from(responsePage));
	}

	/**
	 * 본인 소유의 단건 인앱 알림을 읽음 처리한다(타인/미존재 시 404 NOTIFICATION_NOT_FOUND, 기 읽음 시 멱등 200).
	 */
	@Transactional
	public NotificationReadResponse markAsRead(Long userId, Long notificationId) {
		NotificationLog notificationLog = notificationLogRepository
				.findByIdAndRecipientUserId(notificationId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));

		notificationLog.markAsRead(OffsetDateTime.now(notificationClock).truncatedTo(ChronoUnit.MICROS));
		return NotificationReadResponse.from(notificationLog);
	}

	/**
	 * 본인 소유의 모든 미읽음 인앱 알림을 일괄 읽음 처리한다.
	 */
	@Transactional
	public NotificationReadAllResponse markAllAsRead(Long userId) {
		int updatedCount = notificationLogRepository.markAllAsReadByRecipientUserId(
				userId,
				OffsetDateTime.now(notificationClock).truncatedTo(ChronoUnit.MICROS)
		);
		return new NotificationReadAllResponse(updatedCount);
	}

	/**
	 * 기준 시각으로부터 30일이 경과한 인앱 알림 이력을 일괄 삭제한다.
	 */
	@Transactional
	public int cleanupExpiredNotifications(OffsetDateTime now) {
		OffsetDateTime effectiveNow = now != null ? now : OffsetDateTime.now(notificationClock);
		OffsetDateTime cutoff = effectiveNow.minusDays(RETENTION_DAYS);
		int deletedCount = notificationLogRepository.deleteByCreatedAtBefore(cutoff);
		if (deletedCount > 0) {
			log.info("30일 경과 인앱 알림 이력 {}건을 정리했습니다(기준 시각: {}).", deletedCount, cutoff);
		}
		return deletedCount;
	}

	private NotificationLogResponse toResponse(NotificationLog entity) {
		return NotificationLogResponse.from(entity, deserializePayload(entity.getPayloadJson()));
	}

	private int normalizePageSize(int size) {
		if (size <= 0) {
			return DEFAULT_PAGE_SIZE;
		}
		return Math.min(size, MAX_PAGE_SIZE);
	}

	private Long extractProfileId(Map<String, Object> data) {
		if (data == null) {
			return null;
		}
		Object rawProfileId = data.get("profileId");
		if (rawProfileId instanceof Number number) {
			return number.longValue();
		}
		if (rawProfileId instanceof String text && !text.isBlank()) {
			try {
				return Long.parseLong(text.trim());
			} catch (NumberFormatException ignored) {
				return null;
			}
		}
		return null;
	}

	private String serializePayload(Map<String, Object> data) {
		if (data == null || data.isEmpty()) {
			return null;
		}
		try {
			return jsonMapper.writeValueAsString(data);
		} catch (RuntimeException e) {
			log.warn("인앱 알림 payload JSON 직렬화에 실패해 빈 페이로드로 저장합니다: {}", e.getMessage());
			return null;
		}
	}

	private Map<String, Object> deserializePayload(String payloadJson) {
		if (payloadJson == null || payloadJson.isBlank()) {
			return Map.of();
		}
		try {
			Map<String, Object> parsed = jsonMapper.readValue(payloadJson, PAYLOAD_MAP_TYPE);
			return parsed != null ? parsed : Map.of();
		} catch (RuntimeException e) {
			log.warn("인앱 알림 payload JSON 역직렬화에 실패해 빈 맵을 반환합니다: {}", e.getMessage());
			return Map.of();
		}
	}
}
