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
 * 카카오 OAuth2 인가 코드 교환 및 사용자 정보 조회를 수행하는 클라이언트.
 */
@Slf4j
@Component
public class KakaoOAuth2Client implements OAuth2Client {

	private static final String DEFAULT_USER_NAME = "약이음 사용자";

	private final RestClient restClient;
	private final ProviderConfig kakaoConfig;

	@Autowired
	public KakaoOAuth2Client(OAuth2Properties oauth2Properties) {
		this(RestClient.create(), oauth2Properties);
	}

	public KakaoOAuth2Client(RestClient restClient, OAuth2Properties oauth2Properties) {
		this.restClient = restClient;
		this.kakaoConfig = oauth2Properties.kakao();
	}

	@Override
	public AuthProvider provider() {
		return AuthProvider.KAKAO;
	}

	@Override
	public OAuth2UserProfile fetchUserProfile(String authorizationCode, String redirectUri) {
		try {
			String resolvedRedirectUri = StringUtils.hasText(redirectUri)
					? redirectUri.trim()
					: kakaoConfig.redirectUri();

			String accessToken = requestAccessToken(authorizationCode, resolvedRedirectUri);
			KakaoUserInfoResponse userInfo = requestUserInfo(accessToken);

			if (userInfo == null || userInfo.id() == null) {
				throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
			}

			String providerId = String.valueOf(userInfo.id());
			String email = resolveEmail(userInfo, providerId);
			String name = resolveName(userInfo);

			return new OAuth2UserProfile(AuthProvider.KAKAO, providerId, email, name);
		} catch (BusinessException ex) {
			throw ex;
		} catch (RestClientException | IllegalArgumentException ex) {
			log.warn("Kakao OAuth2 exchange failed: {}", ex.getMessage());
			throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
		}
	}

	private String requestAccessToken(String authorizationCode, String redirectUri) {
		MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
		formData.add("grant_type", "authorization_code");
		formData.add("client_id", kakaoConfig.clientId());
		if (StringUtils.hasText(kakaoConfig.clientSecret())) {
			formData.add("client_secret", kakaoConfig.clientSecret());
		}
		formData.add("redirect_uri", redirectUri);
		formData.add("code", authorizationCode);

		KakaoTokenResponse tokenResponse = restClient.post()
				.uri(kakaoConfig.tokenUri())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.accept(MediaType.APPLICATION_JSON)
				.body(formData)
				.retrieve()
				.body(KakaoTokenResponse.class);

		if (tokenResponse == null || !StringUtils.hasText(tokenResponse.accessToken())) {
			throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
		}
		return tokenResponse.accessToken();
	}

	private KakaoUserInfoResponse requestUserInfo(String accessToken) {
		return restClient.get()
				.uri(kakaoConfig.userInfoUri())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.accept(MediaType.APPLICATION_JSON)
				.retrieve()
				.body(KakaoUserInfoResponse.class);
	}

	private String resolveEmail(KakaoUserInfoResponse userInfo, String providerId) {
		if (userInfo.kakaoAccount() != null && StringUtils.hasText(userInfo.kakaoAccount().email())) {
			return userInfo.kakaoAccount().email().trim();
		}
		return "kakao_" + providerId + "@kakao.yakieum.local";
	}

	private String resolveName(KakaoUserInfoResponse userInfo) {
		if (userInfo.kakaoAccount() != null
				&& userInfo.kakaoAccount().profile() != null
				&& StringUtils.hasText(userInfo.kakaoAccount().profile().nickname())) {
			return userInfo.kakaoAccount().profile().nickname().trim();
		}
		return DEFAULT_USER_NAME;
	}

	public record KakaoTokenResponse(
			@JsonProperty("access_token") String accessToken
	) {
	}

	public record KakaoUserInfoResponse(
			Long id,
			@JsonProperty("kakao_account") KakaoAccount kakaoAccount
	) {
		public record KakaoAccount(
				String email,
				KakaoProfile profile
		) {
		}

		public record KakaoProfile(
				String nickname
		) {
		}
	}
}
