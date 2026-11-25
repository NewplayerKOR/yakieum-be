package com.yakieum.domain.notification.entity;

import com.yakieum.domain.user.entity.User;
import com.yakieum.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * PWA Web Push 단말 구독 정보 엔티티.
 */
@Getter
@Entity
@Table(
		name = "push_subscriptions",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_push_subscriptions_endpoint", columnNames = {"endpoint"})
		},
		indexes = {
				@Index(name = "idx_push_subscriptions_user_active", columnList = "user_id, active")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PushSubscription extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(name = "endpoint", nullable = false, length = 1000)
	private String endpoint;

	@Column(name = "p256dh", nullable = false, length = 500)
	private String p256dh;

	@Column(name = "auth", nullable = false, length = 500)
	private String auth;

	@Column(name = "user_agent", length = 500)
	private String userAgent;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Builder
	public PushSubscription(
			User user,
			String endpoint,
			String p256dh,
			String auth,
			String userAgent,
			Boolean active
	) {
		this.user = user;
		this.endpoint = endpoint;
		this.p256dh = p256dh;
		this.auth = auth;
		this.userAgent = userAgent;
		this.active = active != null ? active : true;
	}

	/**
	 * 동일 endpoint 재구독 시 소유 회원 및 암호화 키를 갱신하고 활성화한다.
	 */
	public void refresh(User user, String p256dh, String auth, String userAgent) {
		this.user = user;
		this.p256dh = p256dh;
		this.auth = auth;
		this.userAgent = userAgent;
		this.active = true;
	}

	/**
	 * 구독 해제 또는 만료(404/410) 시 비활성화한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
