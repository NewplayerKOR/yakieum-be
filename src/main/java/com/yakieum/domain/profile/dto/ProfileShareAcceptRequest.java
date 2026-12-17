package com.yakieum.domain.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 보호자 공유 초대 코드 수락 요청 DTO이다 (API_SPEC.md 5.5절).
 *
 * <p>전달된 초대 코드는 서비스에서 앞뒤 공백 제거 및 대문자 정규화를 거친 뒤 유효성을 검증한다.
 */
public record ProfileShareAcceptRequest(
		@NotBlank(message = "초대 코드는 필수입니다.")
		@Size(max = 64, message = "초대 코드는 64자 이하여야 합니다.")
		String inviteCode
) {
}
