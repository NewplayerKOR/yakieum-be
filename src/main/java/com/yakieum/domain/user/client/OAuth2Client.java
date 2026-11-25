package com.yakieum.domain.user.client;

import com.yakieum.domain.user.entity.AuthProvider;

/**
 * OAuth2 공급자별 인가 코드 교환 및 사용자 정보 조회를 수행하는 전략 인터페이스.
 */
public interface OAuth2Client {

	/**
	 * 본 클라이언트가 지원하는 OAuth2 공급자 타입을 반환한다.
	 */
	AuthProvider provider();

	/**
	 * 프론트엔드가 전달한 인가 코드로 Access Token을 발급받고 소셜 사용자 프로필을 조회한다.
	 *
	 * @param authorizationCode OAuth2 인가 코드
	 * @param redirectUri       요청 시 사용한 Redirect URI (null/공백 시 서버 기본 설정값 사용)
	 * @return 표준화된 소셜 사용자 프로필
	 */
	OAuth2UserProfile fetchUserProfile(String authorizationCode, String redirectUri);
}
