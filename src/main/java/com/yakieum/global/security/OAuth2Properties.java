package com.yakieum.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카카오 및 구글 OAuth2 소셜 로그인 외부 연동 설정을 바인딩한다.
 * 소셜 로그인 인증 서비스가 인가 코드 교환과 사용자 프로필 조회 엔드포인트를 참조할 때 사용한다.
 *
 * @param kakao  카카오 OAuth2 연동 설정
 * @param google 구글 OAuth2 연동 설정
 */
@ConfigurationProperties(prefix = "oauth2")
public record OAuth2Properties(
		ProviderConfig kakao,
		ProviderConfig google
) {

	/**
	 * 개별 OAuth2 공급자의 클라이언트 자격 증명과 연동 엔드포인트 정보를 보관한다.
	 *
	 * @param clientId     애플리케이션 Client ID (REST API 키)
	 * @param clientSecret 애플리케이션 Client Secret
	 * @param redirectUri  기본 인가 코드 콜백 Redirect URI
	 * @param tokenUri     인가 코드를 Access Token으로 교환하는 토큰 엔드포인트 URI
	 * @param userInfoUri  Access Token으로 사용자 프로필을 조회하는 엔드포인트 URI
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
