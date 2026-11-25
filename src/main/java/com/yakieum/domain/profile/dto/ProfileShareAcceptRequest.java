package com.yakieum.domain.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 보호자 공유 초대 코드 수락 요청 DTO (API_SPEC.md 5.5절).
 */
public record ProfileShareAcceptRequest(
		@NotBlank(message = "초대 코드는 필수입니다.")
		@Size(max = 64, message = "초대 코드는 64자 이하여야 합니다.")
		String inviteCode
) {
}
