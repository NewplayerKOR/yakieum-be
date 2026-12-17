package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.ProfileShare;
import com.yakieum.domain.profile.entity.ShareRole;
import com.yakieum.domain.profile.entity.ShareStatus;

/**
 * 보호자 공유 초대 코드 수락 완료 응답 DTO이다 (API_SPEC.md 5.5절).
 */
public record ProfileShareAcceptResponse(
		Long shareId,
		Long profileId,
		String profileName,
		String ownerName,
		ShareRole shareRole,
		boolean receiveMissedAlert,
		ShareStatus status
) {

	/**
	 * 수락 완료된 {@link ProfileShare} 엔티티와 연관 프로필·소유자 정보를 응답 DTO로 변환한다.
	 */
	public static ProfileShareAcceptResponse from(ProfileShare share) {
		return new ProfileShareAcceptResponse(
				share.getId(),
				share.getProfile().getId(),
				share.getProfile().getName(),
				share.getProfile().getOwnerUser().getName(),
				share.getShareRole(),
				share.isReceiveMissedAlert(),
				share.getStatus()
		);
	}
}
