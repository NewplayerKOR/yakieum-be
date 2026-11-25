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
 * 인앱 알림 이력함 엔티티 (SRS.md 5.11절 F6, API_SPEC.md 10.7~10.9절).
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

	@Column(name = "payload_json", columnDefinition = "TEXT")
	private String payloadJson;

	@ColumnDefault("false")
	@Column(name = "is_read", nullable = false)
	private boolean read = false;

	@Column(name = "read_at")
	private OffsetDateTime readAt;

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
	 * 알림을 읽음 처리한다. 이미 읽음 상태인 경우 기존 readAt을 유지한다(멱등).
	 */
	public void markAsRead(OffsetDateTime readAt) {
		if (!this.read) {
			this.read = true;
			this.readAt = readAt != null ? readAt : OffsetDateTime.now();
		}
	}
}
