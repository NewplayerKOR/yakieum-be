package com.yakieum.domain.profile.dto;

import com.yakieum.domain.profile.entity.ShareRole;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 보호자 공유 초대 코드 발급 요청 DTO이다 (API_SPEC.md 5.4절).
 *
 * <p>모든 필드는 선택 입력이며 생략 시 서비스에서 기본값(CAREGIVER_EDITOR, 미복용 알림 수신 true, 유효 시간 24시간)을 적용한다.
 */
public record ProfileShareInviteRequest(
		ShareRole shareRole,

		Boolean receiveMissedAlert,

		@Min(value = 1, message = "초대 코드 유효 시간은 최소 1시간 이상이어야 합니다.")
		@Max(value = 168, message = "초대 코드 유효 시간은 최대 168시간(7일) 이하여야 합니다.")
		Integer validHours
) {
}
