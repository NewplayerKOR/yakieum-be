package com.yakieum.domain.notification.entity;

import com.yakieum.domain.user.entity.User;
import com.yakieum.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

/**
 * 사용자별 인앱 알림 이력함({@code notification_logs}) 엔티티를 정의한다 (SRS.md 5.11절 F6, API_SPEC.md 10.7~10.9절).
 *
 * <p>방해 금지 시간으로 단말 Web Push 발송이 억제되더라도 수신 허용된 알림은 본 테이블에 적재하며,
 * 일일 유지보수 배치에서 30일 보관 주기가 경과한 이력을 정리한다. 최신순 조회, 미읽음 집계 및
 * 만료 정리를 지원하기 위해 {@code (recipient_user_id, created_at)}, {@code (recipient_user_id, is_read)},
 * {@code created_at} 인덱스를 구성한다.
 */
@Getter
@Entity
@Table(
		name = "notification_logs",
		indexes = {
				@Index(name = "idx_notification_logs_recipient_created", columnList = "recipient_user_id, created_at"),
				@Index(name = "idx_notification_logs_recipient_read", columnList = "recipient_user_id, is_read"),
				@Index(name = "idx_notification_logs_created_at", columnList = "created_at")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationLog extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "recipient_user_id", nullable = false)
	private User recipientUser;

	// 연관 복약 프로필 삭제 이후에도 과거 알림 이력을 보존하기 위해 FK 대신 프로필 ID 값만 저장한다.
	@Column(name = "profile_id")
	private Long profileId;

	@Enumerated(EnumType.STRING)
	@Column(name = "notification_type", nullable = false, length = 50)
	private NotificationType notificationType;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "body", nullable = false, length = 1000)
	private String body;

	@Column(name = "url", length = 500)
	private String url;

	// 딥링크 이동 및 부가 정보 렌더링에 사용하는 페이로드 데이터 맵의 JSON 직렬화 문자열이다.
	@Column(name = "payload_json", columnDefinition = "TEXT")
	private String payloadJson;

	@ColumnDefault("false")
	@Column(name = "is_read", nullable = false)
	private boolean read = false;

	@Column(name = "read_at")
	private OffsetDateTime readAt;

	/**
	 * 인앱 알림 이력 엔티티를 생성하며 {@code read}가 {@code null}이면 미읽음({@code false})으로 초기화한다.
	 */
	@Builder
	public NotificationLog(
			User recipientUser,
			Long profileId,
			NotificationType notificationType,
			String title,
			String body,
			String url,
			String payloadJson,
			Boolean read,
			OffsetDateTime readAt
	) {
		this.recipientUser = recipientUser;
		this.profileId = profileId;
		this.notificationType = notificationType;
		this.title = title;
		this.body = body;
		this.url = url;
		this.payloadJson = payloadJson;
		this.read = read != null ? read : false;
		this.readAt = readAt;
	}

	/**
	 * 알림을 읽음 상태로 전이한다.
	 * 이미 읽음 상태인 이력은 최초 {@code readAt}을 덮어쓰지 않고 그대로 유지해 멱등성을 보장하며,
	 * 전달된 {@code readAt}이 {@code null}이면 현재 시스템 시각으로 폴백한다.
	 *
	 * @param readAt 기록할 최초 읽음 시각({@code null} 허용)
	 */
	public void markAsRead(OffsetDateTime readAt) {
		if (!this.read) {
			this.read = true;
			this.readAt = readAt != null ? readAt : OffsetDateTime.now();
		}
	}
}
