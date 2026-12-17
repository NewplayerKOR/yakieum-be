package com.yakieum.domain.profile.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;
import com.yakieum.domain.user.entity.User;
import java.time.OffsetDateTime;

/**
 * 프로필 공유 보호자 목록 조회 및 설정 수정 응답 DTO이다 (API_SPEC.md 5.6절).
 *
 * <p>{@code @JsonInclude(NON_NULL)}을 적용해 미수락(PENDING) 초대의 빈 {@code sharedUser} 정보와
 * 비소유자 조회 시 마스킹되는 {@code inviteCode}를 JSON 응답에서 생략한다.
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

	/**
	 * 공유 엔티티를 응답 DTO로 변환한다.
	 *
	 * <p>초대 코드 탈취를 막기 위해 소유자 조회({@code includeInviteCode = true})이면서
	 * 미수락({@link ShareStatus#PENDING}) 상태일 때만 {@code inviteCode}를 노출하고 그 외에는 null로 마스킹한다.
	 */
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
