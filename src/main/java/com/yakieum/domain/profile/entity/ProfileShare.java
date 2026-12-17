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
 * 보호자 간 프로필 공유 초대 코드, 위임 권한(ShareRole), 상태(ShareStatus) 및 미복용 알림 설정을 관리하는 엔티티이다.
 *
 * <p>초대 발급 직후에는 {@code sharedUser}가 {@code null}인 {@link ShareStatus#PENDING} 상태로 저장되며,
 * 보호자가 초대 코드를 수락하면 {@code sharedUser}가 연결되고 {@link ShareStatus#ACCEPTED}로 전환된다.
 * {@code invite_code}와 {@code (profile_id, shared_user_id)} 유니크 제약으로 중복 코드와 중복 공유를 방지한다.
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
	 * 대기(PENDING) 중인 초대에 수락 보호자 회원을 연결하고 상태를 ACCEPTED로 전환한다.
	 */
	public void accept(User acceptingUser) {
		this.sharedUser = acceptingUser;
		this.status = ShareStatus.ACCEPTED;
	}

	/**
	 * 전달된 non-null 항목에 한해 공유 권한 등급과 미복용 알림 수신 여부를 부분 수정한다.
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
	 * 공유 상태를 REVOKED로 전환하여 해당 보호자의 프로필 접근과 알림 수신 자격을 비활성화한다.
	 */
	public void revoke() {
		this.status = ShareStatus.REVOKED;
	}
}
