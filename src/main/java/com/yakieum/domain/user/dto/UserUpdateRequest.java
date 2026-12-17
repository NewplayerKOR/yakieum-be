package com.yakieum.domain.user.dto;

import jakarta.validation.constraints.Size;

/**
 * 내 계정 정보와 전체 알림 설정 부분 수정({@code PATCH /api/v1/users/me}) 요청 본문을 전달한다 (API_SPEC.md 4.6절).
 *
 * <p>모든 필드는 선택 입력이며, 전달하지 않거나 {@code null}인 항목은 기존 저장 값을 그대로 유지한다.
 */
public record UserUpdateRequest(
		// null이거나 공백이면 기존 이름을 변경하지 않는다.
		@Size(min = 1, max = 100, message = "이름은 1자 이상 100자 이하여야 합니다.")
		String name,

		// null이면 기존 전체 푸시 알림 수신 설정을 유지한다.
		Boolean pushEnabled,

		// IANA 타임존 식별자이며, null이거나 공백이면 기존 타임존을 유지한다.
		@Size(min = 1, max = 50, message = "타임존은 1자 이상 50자 이하여야 합니다.")
		String timezone
) {
}
