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
 * PWA Web Push 단말 구독 정보({@code push_subscriptions}) 엔티티를 정의한다.
 *
 * <p>브라우저 Push 서비스가 발급한 {@code endpoint}에 유니크 제약({@code uk_push_subscriptions_endpoint})을
 * 두어 동일 단말 중복 적재를 차단하며, 회원별 활성 구독 일괄 조회를 위해 {@code (user_id, active)} 복합 인덱스를 구성한다.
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

	// RFC 8291 페이로드 암호화에 사용하는 브라우저 발급 ECDH P-256 공개키이다.
	@Column(name = "p256dh", nullable = false, length = 500)
	private String p256dh;

	// RFC 8291 페이로드 암호화에 사용하는 브라우저 발급 인증 시크릿이다.
	@Column(name = "auth", nullable = false, length = 500)
	private String auth;

	@Column(name = "user_agent", length = 500)
	private String userAgent;

	// 구독 해제 또는 Push 서비스 만료(HTTP 404/410) 감지 시 false로 전환해 재발송 대상에서 제외한다.
	@Column(name = "active", nullable = false)
	private boolean active = true;

	/**
	 * Web Push 구독 엔티티를 생성하며 {@code active}가 {@code null}이면 활성 상태({@code true})로 초기화한다.
	 */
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
	 * 동일 {@code endpoint}로 재구독 요청이 들어왔을 때 소유 회원·암호화 키·단말 정보를 최신 값으로 갱신하고
	 * 활성 상태로 복구한다. 공용 기기에서 다른 계정으로 재로그인한 경우 소유권 이전도 함께 반영한다.
	 *
	 * @param user      구독을 소유할 현재 로그인 회원
	 * @param p256dh    갱신할 ECDH P-256 공개키
	 * @param auth      갱신할 인증 시크릿
	 * @param userAgent 단말 식별용 User-Agent 문자열
	 */
	public void refresh(User user, String p256dh, String auth, String userAgent) {
		this.user = user;
		this.p256dh = p256dh;
		this.auth = auth;
		this.userAgent = userAgent;
		this.active = true;
	}

	/**
	 * 사용자의 구독 해제 요청 또는 Push 서비스 만료 응답(HTTP 404/410) 감지 시 구독을 비활성화한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
