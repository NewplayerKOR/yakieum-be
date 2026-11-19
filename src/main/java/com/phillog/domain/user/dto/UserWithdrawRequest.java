package com.phillog.domain.user.dto;

/**
 * 회원탈퇴 요청 DTO (API_SPEC.md 4.8절).
 * LOCAL 계정은 currentPassword가 필수이며, 소셜 계정은 빈 객체({}) 또는 본문 생략이 허용된다.
 */
public record UserWithdrawRequest(
		String currentPassword
) {
}
