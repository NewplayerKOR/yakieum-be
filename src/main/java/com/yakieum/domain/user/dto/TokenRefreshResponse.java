package com.yakieum.domain.user.dto;

/**
 * 토큰 재발급({@code POST /api/v1/auth/refresh}) 성공 응답 본문을 담는다 (API_SPEC.md 4.4절).
 *
 * <p>새 Access Token만 JSON 본문으로 반환하며, 회전(Rotation)된 새 Refresh Token은
 * 컨트롤러가 {@code HttpOnly} 쿠키({@code Set-Cookie})로 갱신한다.
 */
public record TokenRefreshResponse(
		String accessToken,
		// 새 Access Token 만료 시간이며 단위는 초(second)이다.
		long accessTokenExpiresIn
) {
}
