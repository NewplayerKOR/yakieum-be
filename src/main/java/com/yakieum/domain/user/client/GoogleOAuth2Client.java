package com.yakieum.domain.user.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.OAuth2Properties;
import com.yakieum.global.security.OAuth2Properties.ProviderConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 구글 OAuth2 인가 코드 교환({@code /token})과 OIDC 사용자 정보 조회({@code /oauth2/v3/userinfo})를 수행한다.
 * 구글 계정의 불변 식별자인 OIDC {@code sub} 클레임을 {@code providerId}로 사용한다.
 */
@Slf4j
@Component
public class GoogleOAuth2Client implements OAuth2Client {

	private static final String DEFAULT_USER_NAME = "약이음 사용자";

	private final RestClient restClient;
	private final ProviderConfig googleConfig;

	/**
	 * 스프링 빈 주입용 기본 생성자로, 기본 {@link RestClient} 인스턴스를 생성해 초기화한다.
	 */
	@Autowired
	public GoogleOAuth2Client(OAuth2Properties oauth2Properties) {
		this(RestClient.create(), oauth2Properties);
	}

	/**
	 * 테스트나 커스텀 HTTP 설정을 위해 {@link RestClient}를 외부에서 주입받는 생성자다.
	 */
	public GoogleOAuth2Client(RestClient restClient, OAuth2Properties oauth2Properties) {
		this.restClient = restClient;
		this.googleConfig = oauth2Properties.google();
	}

	@Override
	public AuthProvider provider() {
		return AuthProvider.GOOGLE;
	}

	/**
	 * 구글 인가 코드를 Access Token으로 교환한 뒤 OIDC 사용자 프로필을 조회해 표준 레코드로 반환한다.
	 * OIDC {@code sub} 클레임이 없거나 외부 HTTP 오류가 발생하면 {@code AUTH_OAUTH2_EXCHANGE_FAILED}로 변환한다.
	 */
	@Override
	public OAuth2UserProfile fetchUserProfile(String authorizationCode, String redirectUri) {
		try {
			// 요청에 Redirect URI가 없으면 서버 기본 설정값으로 폴백한다.
			String resolvedRedirectUri = StringUtils.hasText(redirectUri)
					? redirectUri.trim()
					: googleConfig.redirectUri();

			// 1단계: 인가 코드를 구글 Access Token으로 교환하고 OIDC UserInfo를 조회한다.
			String accessToken = requestAccessToken(authorizationCode, resolvedRedirectUri);
			GoogleUserInfoResponse userInfo = requestUserInfo(accessToken);

			// OIDC sub 클레임이 누락되면 구글 계정을 고유 식별할 수 없으므로 교환 실패로 처리한다.
			if (userInfo == null || !StringUtils.hasText(userInfo.sub())) {
				throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
			}

			// 2단계: 이메일·이름이 비어 있는 예외 응답에 대비해 결정적 폴백 이메일과 기본 표시 이름을 적용한다.
			String providerId = userInfo.sub().trim();
			String email = StringUtils.hasText(userInfo.email())
					? userInfo.email().trim()
					: "google_" + providerId + "@google.yakieum.local";
			String name = StringUtils.hasText(userInfo.name())
					? userInfo.name().trim()
					: DEFAULT_USER_NAME;

			return new OAuth2UserProfile(AuthProvider.GOOGLE, providerId, email, name);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalArgumentException ex) {
			log.warn("Google OAuth2 exchange failed: {}", ex.getMessage());
			throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
		}
	}

	/**
	 * 구글 토큰 엔드포인트에 {@code client_secret}을 포함한 폼 요청을 보내 Access Token을 발급받는다.
	 */
	private String requestAccessToken(String authorizationCode, String redirectUri) {
		MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
		formData.add("grant_type", "authorization_code");
		formData.add("client_id", googleConfig.clientId());
		formData.add("client_secret", googleConfig.clientSecret());
		formData.add("redirect_uri", redirectUri);
		formData.add("code", authorizationCode);

		GoogleTokenResponse tokenResponse = restClient.post()
				.uri(googleConfig.tokenUri())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.accept(MediaType.APPLICATION_JSON)
				.body(formData)
				.retrieve()
				.body(GoogleTokenResponse.class);

		if (tokenResponse == null || !StringUtils.hasText(tokenResponse.accessToken())) {
			throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
		}
		return tokenResponse.accessToken();
	}

	/**
	 * 발급받은 구글 Access Token을 Bearer 헤더로 전달해 OIDC 사용자 정보를 조회한다.
	 */
	private GoogleUserInfoResponse requestUserInfo(String accessToken) {
		return restClient.get()
				.uri(googleConfig.userInfoUri())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.accept(MediaType.APPLICATION_JSON)
				.retrieve()
				.body(GoogleUserInfoResponse.class);
	}

	/**
	 * 구글 OAuth2 토큰 교환 응답에서 Access Token을 매핑하는 DTO다.
	 */
	public record GoogleTokenResponse(
			@JsonProperty("access_token") String accessToken
	) {
	}

	/**
	 * 구글 OIDC UserInfo 응답에서 불변 식별자({@code sub})·이메일·표시 이름을 매핑하는 DTO다.
	 */
	public record GoogleUserInfoResponse(
			String sub,
			String email,
			String name
	) {
	}
}
