package com.phillog.domain.profile.dto;

import com.phillog.domain.profile.entity.ShareRole;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 보호자 공유 초대 코드 발급 요청 DTO (API_SPEC.md 5.4절).
 */
public record ProfileShareInviteRequest(
		ShareRole shareRole,

		Boolean receiveMissedAlert,

		@Min(value = 1, message = "초대 코드 유효 시간은 최소 1시간 이상이어야 합니다.")
		@Max(value = 168, message = "초대 코드 유효 시간은 최대 168시간(7일) 이하여야 합니다.")
		Integer validHours
) {
}
