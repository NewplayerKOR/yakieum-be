package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Size;

/**
 * 내 계정 정보 및 전체 알림 설정 부분 수정 요청 DTO (API_SPEC.md 4.6절).
 */
public record UserUpdateRequest(
		@Size(min = 1, max = 100, message = "이름은 1자 이상 100자 이하여야 합니다.")
		String name,

		Boolean pushEnabled,

		@Size(min = 1, max = 50, message = "타임존은 1자 이상 50자 이하여야 합니다.")
		String timezone
) {
}
