package com.phillog.domain.profile.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.phillog.domain.profile.entity.ProfileShare;
import com.phillog.domain.profile.entity.ShareRole;
import com.phillog.domain.profile.entity.ShareStatus;
import com.phillog.domain.user.entity.User;
import java.time.OffsetDateTime;

/**
 * 프로필 공유 보호자 목록 조회 및 수정 응답 DTO (API_SPEC.md 5.6절).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProfileShareResponse(
		Long shareId,
		Long profileId,
		Long sharedUserId,
		String sharedUserName,
		String sharedUserEmail,
		ShareRole shareRole,
		boolean receiveMissedAlert,
		ShareStatus status,
		String inviteCode,
		OffsetDateTime inviteExpiresAt,
		OffsetDateTime createdAt
) {

	public static ProfileShareResponse of(ProfileShare share, boolean includeInviteCode) {
		User sharedUser = share.getSharedUser();
		String exposedInviteCode = (includeInviteCode && share.getStatus() == ShareStatus.PENDING)
				? share.getInviteCode()
				: null;

		return new ProfileShareResponse(
				share.getId(),
				share.getProfile().getId(),
				sharedUser != null ? sharedUser.getId() : null,
				sharedUser != null ? sharedUser.getName() : null,
				sharedUser != null ? sharedUser.getEmail() : null,
				share.getShareRole(),
				share.isReceiveMissedAlert(),
				share.getStatus(),
				exposedInviteCode,
				share.getInviteExpiresAt(),
				share.getCreatedAt()
		);
	}
}
