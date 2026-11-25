package com.yakieum.domain.profile.entity;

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
import jakarta.persistence.UniqueConstraint;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 보호자 간 프로필 공유 및 권한 위임 정보를 관리하는 엔티티.
 */
@Getter
@Entity
@Table(
		name = "profile_shares",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_profile_shares_invite_code", columnNames = {"invite_code"}),
				@UniqueConstraint(name = "uk_profile_shares_profile_user", columnNames = {"profile_id", "shared_user_id"})
		},
		indexes = {
				@Index(name = "idx_profile_shares_shared_user_status", columnList = "shared_user_id, status")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProfileShare extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "profile_id", nullable = false)
	private Profile profile;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "shared_user_id")
	private User sharedUser;

	@Enumerated(EnumType.STRING)
	@Column(name = "share_role", nullable = false, length = 30)
	private ShareRole shareRole = ShareRole.CAREGIVER_EDITOR;

	@Column(name = "invite_code", length = 64)
	private String inviteCode;

	@Column(name = "invite_expires_at")
	private OffsetDateTime inviteExpiresAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 30)
	private ShareStatus status = ShareStatus.PENDING;

	@Column(name = "receive_missed_alert", nullable = false)
	private boolean receiveMissedAlert = true;

	@Builder
	public ProfileShare(
			Profile profile,
			User sharedUser,
			ShareRole shareRole,
			String inviteCode,
			OffsetDateTime inviteExpiresAt,
			ShareStatus status,
			Boolean receiveMissedAlert
	) {
		this.profile = profile;
		this.sharedUser = sharedUser;
		this.shareRole = shareRole != null ? shareRole : ShareRole.CAREGIVER_EDITOR;
		this.inviteCode = inviteCode;
		this.inviteExpiresAt = inviteExpiresAt;
		this.status = status != null ? status : ShareStatus.PENDING;
		this.receiveMissedAlert = receiveMissedAlert != null ? receiveMissedAlert : true;
	}

	/**
	 * 초대 코드를 수락하여 공유 대상 회원과 ACCEPTED 상태를 설정한다.
	 */
	public void accept(User acceptingUser) {
		this.sharedUser = acceptingUser;
		this.status = ShareStatus.ACCEPTED;
	}

	/**
	 * 공유 권한 및 미복용 알림 수신 설정을 수정한다.
	 */
	public void updateShareSettings(ShareRole shareRole, Boolean receiveMissedAlert) {
		if (shareRole != null) {
			this.shareRole = shareRole;
		}
		if (receiveMissedAlert != null) {
			this.receiveMissedAlert = receiveMissedAlert;
		}
	}

	/**
	 * 공유 권한을 회수(REVOKED) 상태로 전환한다.
	 */
	public void revoke() {
		this.status = ShareStatus.REVOKED;
	}
}
