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
 * 카카오 OAuth2 인가 코드 교환({@code /oauth/token})과 사용자 정보 조회({@code /v2/user/me})를 수행한다.
 * 카카오 계정 동의 항목 설정에 따라 이메일이나 닉네임이 누락될 수 있어 서비스 내부 폴백 규칙으로 필수 프로필 값을 보완한다.
 */
@Slf4j
@Component
public class KakaoOAuth2Client implements OAuth2Client {

	private static final String DEFAULT_USER_NAME = "약이음 사용자";

	private final RestClient restClient;
	private final ProviderConfig kakaoConfig;

	/**
	 * 스프링 빈 주입용 기본 생성자로, 기본 {@link RestClient} 인스턴스를 생성해 초기화한다.
	 */
	@Autowired
	public KakaoOAuth2Client(OAuth2Properties oauth2Properties) {
		this(RestClient.create(), oauth2Properties);
	}

	/**
	 * 테스트나 커스텀 HTTP 설정을 위해 {@link RestClient}를 외부에서 주입받는 생성자다.
	 */
	public KakaoOAuth2Client(RestClient restClient, OAuth2Properties oauth2Properties) {
		this.restClient = restClient;
		this.kakaoConfig = oauth2Properties.kakao();
	}

	@Override
	public AuthProvider provider() {
		return AuthProvider.KAKAO;
	}

	/**
	 * 카카오 인가 코드를 Access Token으로 교환한 뒤 사용자 프로필을 조회해 표준 레코드로 반환한다.
	 * 외부 HTTP 오류나 잘못된 URI 예외는 내부 구현 노출을 막기 위해 {@code AUTH_OAUTH2_EXCHANGE_FAILED}로 통합 변환한다.
	 */
	@Override
	public OAuth2UserProfile fetchUserProfile(String authorizationCode, String redirectUri) {
		try {
			// 요청에 Redirect URI가 없으면 서버 기본 설정값으로 폴백한다.
			String resolvedRedirectUri = StringUtils.hasText(redirectUri)
					? redirectUri.trim()
					: kakaoConfig.redirectUri();

			// 1단계: 인가 코드를 카카오 Access Token으로 교환하고 사용자 정보를 조회한다.
			String accessToken = requestAccessToken(authorizationCode, resolvedRedirectUri);
			KakaoUserInfoResponse userInfo = requestUserInfo(accessToken);

			if (userInfo == null || userInfo.id() == null) {
				throw new BusinessException(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);
			}

			// 2단계: 카카오 숫자형 회원 ID를 문자열 식별자로 정규화하고 누락 필드에 폴백을 적용한다.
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

	/**
	 * 카카오 토큰 엔드포인트에 {@code application/x-www-form-urlencoded} 요청을 보내 Access Token을 발급받는다.
	 */
	private String requestAccessToken(String authorizationCode, String redirectUri) {
		MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
		formData.add("grant_type", "authorization_code");
		formData.add("client_id", kakaoConfig.clientId());
		// 카카오는 앱 설정에 따라 Client Secret 사용이 선택 사항이므로 설정된 경우에만 전송한다.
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

	/**
	 * 발급받은 카카오 Access Token을 Bearer 헤더로 전달해 사용자 계정 정보를 조회한다.
	 */
	private KakaoUserInfoResponse requestUserInfo(String accessToken) {
		return restClient.get()
				.uri(kakaoConfig.userInfoUri())
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.accept(MediaType.APPLICATION_JSON)
				.retrieve()
				.body(KakaoUserInfoResponse.class);
	}

	/**
	 * 카카오 계정 이메일을 추출하며 미제공 시 {@code users.email} NOT NULL·유니크 제약을 충족하는 결정적 폴백 이메일을 생성한다.
	 */
	private String resolveEmail(KakaoUserInfoResponse userInfo, String providerId) {
		if (userInfo.kakaoAccount() != null && StringUtils.hasText(userInfo.kakaoAccount().email())) {
			return userInfo.kakaoAccount().email().trim();
		}
		return "kakao_" + providerId + "@kakao.yakieum.local";
	}

	/**
	 * 카카오 프로필 닉네임을 추출하며 비어 있으면 서비스 기본 표시 이름으로 폴백한다.
	 */
	private String resolveName(KakaoUserInfoResponse userInfo) {
		if (userInfo.kakaoAccount() != null
				&& userInfo.kakaoAccount().profile() != null
				&& StringUtils.hasText(userInfo.kakaoAccount().profile().nickname())) {
			return userInfo.kakaoAccount().profile().nickname().trim();
		}
		return DEFAULT_USER_NAME;
	}

	/**
	 * 카카오 OAuth2 토큰 교환 응답에서 Access Token을 매핑하는 DTO다.
	 */
	public record KakaoTokenResponse(
			@JsonProperty("access_token") String accessToken
	) {
	}

	/**
	 * 카카오 사용자 정보 조회 응답({@code /v2/user/me})의 고유 ID와 중첩 계정 정보를 매핑하는 DTO다.
	 */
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
