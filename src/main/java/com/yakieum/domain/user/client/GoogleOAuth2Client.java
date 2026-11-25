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
 * 구글 OAuth2 인가 코드 교환 및 사용자 정보 조회를 수행하는 클라이언트.
 */
@Slf4j
@Component
public class GoogleOAuth2Client implements OAuth2Client {

	private static final String DEFAULT_USER_NAME = "필로그 사용자";

	private final RestClient restClient;
	private final ProviderConfig googleConfig;

	@Autowired
	public GoogleOAuth2Client(OAuth2Properties oauth2Properties) {
		this(RestClient.create(), oauth2Properties);
	}

	public GoogleOAuth2Client(RestClient restClient, OAuth2Properties oauth2Properties) {
		this.restClient = restClient;
		this.googleConfig = oauth2Properties.google();
	}

	@Override
	public AuthProvider provider() {
		return AuthProvider.GOOGLE;
	}

	@Override
	public OAuth2UserProfile fetchUserProfile(String authorizationCode, String redirectUri) {
		try {
			String resolvedRedirectUri = StringUtils.hasText(redirectUri)
					? redirectUri.trim()
					: googleConfig.redirectUri();

			String accessToken = requestAccessToken(authorizationCode, resolvedRedirectUri);
			GoogleUserInfoResponse userInfo = requestUserInfo(accessToken);

			if (userInfo == null || !StringUtils.hasText(userInfo.sub())) {
				throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
			}

			String providerId = userInfo.sub().trim();
			String email = StringUtils.hasText(userInfo.email())
					? userInfo.email().trim()
					: "google_" + providerId + "@google.phillog.local";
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

	private GoogleUserInfoResponse requestUserInfo(String accessToken) {
		return restClient.get()
				.uri(googleConfig.userInfoUri())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.accept(MediaType.APPLICATION_JSON)
				.retrieve()
				.body(GoogleUserInfoResponse.class);
	}

	public record GoogleTokenResponse(
			@JsonProperty("access_token") String accessToken
	) {
	}

	public record GoogleUserInfoResponse(
			String sub,
			String email,
			String name
	) {
	}
}
