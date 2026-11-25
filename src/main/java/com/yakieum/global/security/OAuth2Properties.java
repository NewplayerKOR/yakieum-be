package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 및 구글 OAuth2 소셜 로그인 외부 연동 프로퍼티.
 *
 * @param kakao  카카오 OAuth2 설정
 * @param google 구글 OAuth2 설정
 */
@ConfigurationProperties(prefix = "oauth2")
public record OAuth2Properties(
		ProviderConfig kakao,
		ProviderConfig google
) {

	/**
	 * 개별 OAuth2 공급자 연동 설정.
	 *
	 * @param clientId     애플리케이션 Client ID (REST API 키)
	 * @param clientSecret 애플리케이션 Client Secret
	 * @param redirectUri  기본 인가 코드 콜백 Redirect URI
	 * @param tokenUri     인가 코드 -> Access Token 교환 엔드포인트 URI
	 * @param userInfoUri  Access Token -> 사용자 프로필 조회 엔드포인트 URI
	 */
	public record ProviderConfig(
			String clientId,
			String clientSecret,
			String redirectUri,
			String tokenUri,
			String userInfoUri
	) {
	}
}
