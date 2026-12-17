package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.dto.NotificationHistoryResponse;
import com.yakieum.domain.notification.dto.NotificationLogResponse;
import com.yakieum.domain.notification.dto.NotificationReadAllResponse;
import com.yakieum.domain.notification.dto.NotificationReadResponse;
import com.yakieum.domain.notification.dto.WebPushPayload;
import com.yakieum.domain.notification.entity.NotificationLog;
import com.yakieum.domain.notification.entity.NotificationType;
import com.yakieum.domain.notification.repository.NotificationLogRepository;
import com.yakieum.domain.user.entity.User;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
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
 * 인앱 알림 이력함 적재·목록 조회·읽음 처리 및 30일 보관 주기 정리를 담당하는 서비스이다
 * (SRS.md 5.11절 F6, API_SPEC.md 10.7~10.9절).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationHistoryService {

	private static final int DEFAULT_PAGE_SIZE = 20;
	private static final int MAX_PAGE_SIZE = 50;
	// 인앱 알림 이력 보관 정책(30일)에 따라 만료 정리 기준을 산출할 때 사용한다.
	private static final int RETENTION_DAYS = 30;
	private static final TypeReference<Map<String, Object>> PAYLOAD_MAP_TYPE = new TypeReference<>() {};

	private final NotificationLogRepository notificationLogRepository;
	private final JsonMapper jsonMapper;

	@Qualifier("notificationClock")
	private final Clock notificationClock;

	/**
	 * 알림 수신 대상 사용자들의 인앱 알림 이력을 독립 트랜잭션({@code REQUIRES_NEW})으로 일괄 적재한다.
	 *
	 * <p>비동기 Web Push 발송 파이프라인({@code AFTER_COMMIT} → Virtual Thread) 내부에서 호출되므로,
	 * 완료된 이전 도메인 트랜잭션에 참여하지 않고 새 트랜잭션으로 안전하게 커밋하기 위해 {@code REQUIRES_NEW}를 적용한다.
	 *
	 * @param recipients 알림 수신 설정을 통과한 대상 회원 컬렉션
	 * @param notificationType 기록할 인앱 알림 유형
	 * @param payload 제목·본문·딥링크 URL·부가 데이터 맵을 담은 공통 페이로드
	 * @return 영속화된 {@link NotificationLog} 목록(필수 인자가 비어 있으면 빈 리스트)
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
	 * 인증 사용자의 인앱 알림 이력함을 최신순({@code createdAt DESC, id DESC})으로 페이지네이션 조회하고
	 * 배지 표시에 필요한 전체 미읽음 건수를 함께 반환한다.
	 *
	 * @param userId 조회할 인증 회원 ID
	 * @param unreadOnly {@code true}이면 미읽음 알림만 필터링한다
	 * @param page 0부터 시작하는 페이지 번호(음수는 0으로 보정한다)
	 * @param size 페이지 크기(0 이하는 기본 20, 최대 50으로 제한한다)
	 * @return 전체 미읽음 건수와 페이지네이션된 알림 이력 응답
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
	 * 본인 소유의 단건 인앱 알림을 읽음 처리한다.
	 *
	 * <p>타인 소유이거나 존재하지 않는 ID는 존재 여부를 노출하지 않기 위해 동일하게 {@code 404 NOTIFICATION_NOT_FOUND}를
	 * 반환하며, 이미 읽음 상태인 알림은 기존 읽음 시각을 유지한 채 멱등 응답을 반환한다.
	 *
	 * @param userId 요청한 인증 회원 ID
	 * @param notificationId 읽음 처리할 알림 이력 ID
	 * @return 읽음 상태와 읽음 시각 응답
	 * @throws BusinessException 알림이 없거나 본인 소유가 아니면 {@link ErrorCode#NOTIFICATION_NOT_FOUND}를 발생시킨다.
	 */
	@Transactional
	public NotificationReadResponse markAsRead(Long userId, Long notificationId) {
		NotificationLog notificationLog = notificationLogRepository
				.findByIdAndRecipientUserId(notificationId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND));

		// PostgreSQL TIMESTAMPTZ의 마이크로초 정밀도와 맞추기 위해 나노초 이하 자릿수를 절삭한다.
		notificationLog.markAsRead(OffsetDateTime.now(notificationClock).truncatedTo(ChronoUnit.MICROS));
		return NotificationReadResponse.from(notificationLog);
	}

	/**
	 * 본인 소유의 모든 미읽음 인앱 알림을 벌크 {@code UPDATE}로 일괄 읽음 처리한다.
	 *
	 * @param userId 요청한 인증 회원 ID
	 * @return 이번에 읽음 상태로 전환된 알림 건수 응답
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
	 *
	 * @param now 만료 기준 시각({@code null}이면 {@code notificationClock}의 현재 시각을 사용한다)
	 * @return 삭제된 만료 알림 이력 건수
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

	// 부가 payload 직렬화 실패로 인앱 알림 본문 저장 자체가 중단되지 않도록 null로 폴백한다.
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

	// 저장된 과거 JSON 형식이 손상되었더라도 목록 조회 전체가 실패하지 않도록 빈 맵으로 폴백한다.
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
