package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import java.time.OffsetDateTime;

/**
 * 보호자 공유 초대 코드 발급 응답 DTO (API_SPEC.md 5.4절).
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
