package com.yakieum.global.security;

import java.security.Principal;

/**
 * Spring Security 컨텍스트에 저장되는 인증된 사용자 주체 정보.
 *
 * @param userId 회원 고유 식별자 (PK)
 * @param email  회원 로그인 이메일
 */
public record CustomUserPrincipal(
		Long userId,
		String email
) implements Principal {

	@Override
	public String getName() {
		return String.valueOf(userId);
	}
}
