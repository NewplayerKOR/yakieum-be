package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import java.time.OffsetDateTime;

/**
 * 보호자 공유 초대 코드 발급 응답 DTO이다 (API_SPEC.md 5.4절).
 */
public record ProfileShareInviteResponse(
		Long shareId,
		Long profileId,
		String inviteCode,
		ShareRole shareRole,
		boolean receiveMissedAlert,
		OffsetDateTime inviteExpiresAt,
		ShareStatus status
) {

	/**
	 * 신규 발급된 PENDING 상태의 공유 엔티티를 초대 응답 DTO로 변환한다.
	 */
	public static ProfileShareInviteResponse from(ProfileShare share) {
		return new ProfileShareInviteResponse(
				share.getId(),
				share.getProfile().getId(),
				share.getInviteCode(),
				share.getShareRole(),
				share.isReceiveMissedAlert(),
				share.getInviteExpiresAt(),
				share.getStatus()
		);
	}
}
