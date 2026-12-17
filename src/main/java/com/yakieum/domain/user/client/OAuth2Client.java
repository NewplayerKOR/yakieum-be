package com.yakieum.domain.user.client;

import com.yakieum.domain.user.entity.AuthProvider;

/**
 * OAuth2 공급자별 인가 코드 교환과 사용자 정보 조회를 추상화하는 전략 인터페이스다.
 * {@code AuthService}가 요청 공급자({@link AuthProvider})에 일치하는 구현체를 선택해 호출한다.
 */
public interface OAuth2Client {

	/**
	 * 본 클라이언트가 지원하는 OAuth2 공급자 타입을 반환한다.
	 */
	AuthProvider provider();

	/**
	 * 프론트엔드가 전달한 인가 코드로 공급자 Access Token을 교환한 뒤 소셜 사용자 프로필을 조회한다.
	 *
	 * @param authorizationCode OAuth2 공급자가 발급한 1회용 인가 코드
	 * @param redirectUri       인가 요청 시 사용한 Redirect URI({@code null} 또는 공백이면 서버 기본 설정값을 사용한다)
	 * @return 서비스 표준 형식으로 정규화된 소셜 사용자 프로필
	 * @throws com.yakieum.global.error.BusinessException 외부 통신 실패·잘못된 인가 코드·필수 식별자 누락 시 {@code AUTH_OAUTH2_EXCHANGE_FAILED} 예외를 발생시킨다
	 */
	OAuth2UserProfile fetchUserProfile(String authorizationCode, String redirectUri);
}
