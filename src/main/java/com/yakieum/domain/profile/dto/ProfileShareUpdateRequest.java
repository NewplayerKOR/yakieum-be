package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.ShareRole;

/**
 * 공유 보호자 권한 및 미복용 알림 설정 부분 수정(PATCH) 요청 DTO이다 (API_SPEC.md 5.6절).
 *
 * <p>공유받은 보호자 본인이 요청할 때는 {@code receiveMissedAlert}만 전달할 수 있으며 {@code shareRole}을 포함하면 거부된다.
 */
public record ProfileShareUpdateRequest(
		ShareRole shareRole,
		Boolean receiveMissedAlert
) {
}
