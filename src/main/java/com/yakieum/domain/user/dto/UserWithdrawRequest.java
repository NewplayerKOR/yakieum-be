package com.yakieum.domain.user.dto;

/**
 * 회원탈퇴({@code DELETE /api/v1/users/me}) 요청 본문을 전달한다 (API_SPEC.md 4.8절).
 *
 * <p>비밀번호 검증 여부는 회원의 인증 제공자({@code AuthProvider})에 따라 달라진다.
 * {@code LOCAL} 계정은 {@code currentPassword} 입력이 필수이며, 소셜 로그인 계정은
 * 빈 객체({@code {}}) 전달이나 요청 본문 생략을 허용한다.
 */
public record UserWithdrawRequest(
		// LOCAL 계정 탈퇴 시 필수 비밀번호이며, 소셜 로그인 계정에서는 null 또는 생략을 허용한다.
		String currentPassword
) {
}
