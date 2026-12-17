package com.yakieum.global.security;

import java.security.Principal;

/**
 * Spring Security {@code SecurityContext}에 저장하는 인증된 사용자 주체 정보를 표현한다.
 * {@link JwtTokenProvider}가 Access Token 클레임에서 생성하고 {@link JwtAuthenticationFilter}가 등록하며,
 * 도메인 컨트롤러·서비스와 {@link RateLimitFilter}가 현재 요청 회원을 식별할 때 참조한다.
 *
 * @param userId 회원 고유 식별자 (PK)
 * @param email  회원 로그인 이메일
 */
public record CustomUserPrincipal(
		Long userId,
		String email
) implements Principal {

	/**
	 * {@link Principal} 규약에 따라 회원 식별자({@code userId}) 문자열을 주체 이름으로 반환한다.
	 */
	@Override
	public String getName() {
		return String.valueOf(userId);
	}
}
