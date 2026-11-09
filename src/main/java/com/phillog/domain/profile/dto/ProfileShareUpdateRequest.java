package com.phillog.domain.profile.dto;

import com.phillog.domain.profile.entity.ShareRole;

/**
 * 공유 보호자 권한 및 미복용 알림 설정 수정(PATCH) 요청 DTO (API_SPEC.md 5.6절).
 */
public record ProfileShareUpdateRequest(
		ShareRole shareRole,
		Boolean receiveMissedAlert
) {
}
