package com.yakieum.domain.user.client;

import com.yakieum.domain.user.entity.AuthProvider;

/**
 * 외부 OAuth2 공급자(카카오, 구글)에서 조회한 사용자 정보를 서비스 표준 형식으로 정규화한 프로필 레코드다.
 *
 * @param provider   소셜 로그인 공급자({@code KAKAO}, {@code GOOGLE})
 * @param providerId 공급자 내부 회원 고유 식별자
 * @param email      회원 이메일(공급자가 이메일을 제공하지 않으면 로컬 폴백 이메일을 사용한다)
 * @param name       회원 표시 이름 또는 닉네임(미제공 시 기본 표시 이름을 사용한다)
 */
public record OAuth2UserProfile(
		AuthProvider provider,
		String providerId,
		String email,
		String name
) {
}
