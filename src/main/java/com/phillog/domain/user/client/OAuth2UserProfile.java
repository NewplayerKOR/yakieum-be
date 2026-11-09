package com.phillog.domain.user.client;

import com.phillog.domain.user.entity.AuthProvider;

/**
 * 외부 OAuth2 공급자(카카오, 구글)로부터 조회한 표준화된 소셜 사용자 프로필 정보.
 *
 * @param provider   소셜 로그인 공급자 (KAKAO, GOOGLE)
 * @param providerId 공급자 내부 회원 고유 식별자
 * @param email      회원 이메일 (카카오 이메일 미제공 시 폴백 이메일)
 * @param name       회원 표시 이름/닉네임
 */
public record OAuth2UserProfile(
		AuthProvider provider,
		String providerId,
		String email,
		String name
) {
}
