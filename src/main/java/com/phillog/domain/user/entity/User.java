package com.phillog.domain.user.entity;

import com.phillog.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 서비스 로그인 주체(회원 계정) 엔티티.
 */
@Getter
@Entity
@Table(
		name = "users",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_users_email", columnNames = {"email"}),
				@UniqueConstraint(name = "uk_users_provider", columnNames = {"auth_provider", "provider_id"})
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "email", nullable = false, length = 255)
	private String email;

	@Column(name = "password_hash", length = 255)
	private String passwordHash;

	@Column(name = "name", nullable = false, length = 100)
	private String name;

	@Enumerated(EnumType.STRING)
	@Column(name = "auth_provider", nullable = false, length = 30)
	private AuthProvider authProvider;

	@Column(name = "provider_id", length = 255)
	private String providerId;

	@Column(name = "push_enabled", nullable = false)
	private boolean pushEnabled = true;

	@Column(name = "timezone", nullable = false, length = 50)
	private String timezone = "Asia/Seoul";

	@Builder
	public User(
			String email,
			String passwordHash,
			String name,
			AuthProvider authProvider,
			String providerId,
			Boolean pushEnabled,
			String timezone
	) {
		this.email = email;
		this.passwordHash = passwordHash;
		this.name = name;
		this.authProvider = authProvider != null ? authProvider : AuthProvider.LOCAL;
		this.providerId = providerId;
		this.pushEnabled = pushEnabled != null ? pushEnabled : true;
		this.timezone = (timezone != null && !timezone.isBlank()) ? timezone : "Asia/Seoul";
	}

	/**
	 * 회원 기본 정보 및 알림 설정을 변경한다.
	 */
	public void updateInfo(String name, Boolean pushEnabled, String timezone) {
		if (name != null && !name.isBlank()) {
			this.name = name;
		}
		if (pushEnabled != null) {
			this.pushEnabled = pushEnabled;
		}
		if (timezone != null && !timezone.isBlank()) {
			this.timezone = timezone;
		}
	}

	/**
	 * 회원의 암호화된 비밀번호 해시를 갱신한다.
	 */
	public void updatePasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}
}
