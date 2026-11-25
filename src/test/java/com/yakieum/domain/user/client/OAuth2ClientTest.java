package com.yakieum.domain.user.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.OAuth2Properties;
import com.yakieum.global.security.OAuth2Properties.ProviderConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * KakaoOAuth2Client 및 GoogleOAuth2Client 외부 API 응답 모의(Mock) 단위 테스트.
 */
class OAuth2ClientTest {

	private MockRestServiceServer mockServer;
	private KakaoOAuth2Client kakaoOAuth2Client;
	private GoogleOAuth2Client googleOAuth2Client;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder();
		this.mockServer = MockRestServiceServer.bindTo(builder).build();
		RestClient restClient = builder.build();

		OAuth2Properties properties = new OAuth2Properties(
				new ProviderConfig(
						"kakao-client-id",
						"kakao-client-secret",
						"http://localhost:3000/auth/callback/kakao",
						"https://kauth.kakao.com/oauth/token",
						"https://kapi.kakao.com/v2/user/me"
				),
				new ProviderConfig(
						"google-client-id",
						"google-client-secret",
						"http://localhost:3000/auth/callback/google",
						"https://oauth2.googleapis.com/token",
						"https://www.googleapis.com/oauth2/v3/userinfo"
				)
		);

		this.kakaoOAuth2Client = new KakaoOAuth2Client(restClient, properties);
		this.googleOAuth2Client = new GoogleOAuth2Client(restClient, properties);
	}

	@Test
	@DisplayName("카카오 인가 코드로 토큰 교환 및 사용자 프로필(id, email, nickname)을 정상 조회한다")
	void kakaoFetchUserProfileSuccess() {
		mockServer.expect(requestTo("https://kauth.kakao.com/oauth/token"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess(
						"""
						{
						  "access_token": "kakao-access-token"
						}
						""",
						MediaType.APPLICATION_JSON
				));

		mockServer.expect(requestTo("https://kapi.kakao.com/v2/user/me"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer kakao-access-token"))
				.andRespond(withSuccess(
						"""
						{
						  "id": 987654321,
						  "kakao_account": {
						    "email": "kakao_user@kakao.com",
						    "profile": {
						      "nickname": "김보호"
						    }
						  }
						}
						""",
						MediaType.APPLICATION_JSON
				));

		OAuth2UserProfile profile = kakaoOAuth2Client.fetchUserProfile("kakao-auth-code", null);

		assertThat(profile.provider()).isEqualTo(AuthProvider.KAKAO);
		assertThat(profile.providerId()).isEqualTo("987654321");
		assertThat(profile.email()).isEqualTo("kakao_user@kakao.com");
		assertThat(profile.name()).isEqualTo("김보호");
		mockServer.verify();
	}

	@Test
	@DisplayName("구글 인가 코드로 토큰 교환 및 사용자 프로필(sub, email, name)을 정상 조회한다")
	void googleFetchUserProfileSuccess() {
		mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess(
						"""
						{
						  "access_token": "google-access-token"
						}
						""",
						MediaType.APPLICATION_JSON
				));

		mockServer.expect(requestTo("https://www.googleapis.com/oauth2/v3/userinfo"))
				.andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer google-access-token"))
				.andRespond(withSuccess(
						"""
						{
						  "sub": "google-sub-12345",
						  "email": "google_user@gmail.com",
						  "name": "이보호"
						}
						""",
						MediaType.APPLICATION_JSON
				));

		OAuth2UserProfile profile = googleOAuth2Client.fetchUserProfile(
				"google-auth-code",
				"http://localhost:3000/auth/callback/google"
		);

		assertThat(profile.provider()).isEqualTo(AuthProvider.GOOGLE);
		assertThat(profile.providerId()).isEqualTo("google-sub-12345");
		assertThat(profile.email()).isEqualTo("google_user@gmail.com");
		assertThat(profile.name()).isEqualTo("이보호");
		mockServer.verify();
	}

	@Test
	@DisplayName("카카오 프로필에 이메일과 닉네임이 누락되면 기본 닉네임(약이음 사용자)과 대체 이메일(@kakao.yakieum.local)을 생성한다")
	void kakaoFetchUserProfileAppliesDefaultNicknameAndFallbackEmail() {
		mockServer.expect(requestTo("https://kauth.kakao.com/oauth/token"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess("{\"access_token\":\"kakao-token\"}", MediaType.APPLICATION_JSON));

		mockServer.expect(requestTo("https://kapi.kakao.com/v2/user/me"))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess("{\"id\":123456,\"kakao_account\":{}}", MediaType.APPLICATION_JSON));

		OAuth2UserProfile profile = kakaoOAuth2Client.fetchUserProfile("kakao-code", null);

		assertThat(profile.provider()).isEqualTo(AuthProvider.KAKAO);
		assertThat(profile.providerId()).isEqualTo("123456");
		assertThat(profile.email()).isEqualTo("kakao_123456@kakao.yakieum.local");
		assertThat(profile.name()).isEqualTo("약이음 사용자");
		mockServer.verify();
	}

	@Test
	@DisplayName("구글 프로필에 이메일과 이름이 누락되면 기본 닉네임(약이음 사용자)과 대체 이메일(@google.yakieum.local)을 생성한다")
	void googleFetchUserProfileAppliesDefaultNicknameAndFallbackEmail() {
		mockServer.expect(requestTo("https://oauth2.googleapis.com/token"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess("{\"access_token\":\"google-token\"}", MediaType.APPLICATION_JSON));

		mockServer.expect(requestTo("https://www.googleapis.com/oauth2/v3/userinfo"))
				.andExpect(method(HttpMethod.GET))
				.andRespond(withSuccess("{\"sub\":\"sub-999\"}", MediaType.APPLICATION_JSON));

		OAuth2UserProfile profile = googleOAuth2Client.fetchUserProfile("google-code", null);

		assertThat(profile.provider()).isEqualTo(AuthProvider.GOOGLE);
		assertThat(profile.providerId()).isEqualTo("sub-999");
		assertThat(profile.email()).isEqualTo("google_sub-999@google.yakieum.local");
		assertThat(profile.name()).isEqualTo("약이음 사용자");
		mockServer.verify();
	}

	@Test
	@DisplayName("외부 OAuth2 서버에서 토큰 교환 실패(400) 응답 시 AUTH_OAUTH2_EXCHANGE_FAILED 예외로 변환한다")
	void oauth2ExchangeFailureThrowsBusinessException() {
		mockServer.expect(requestTo("https://kauth.kakao.com/oauth/token"))
				.andExpect(method(HttpMethod.POST))
				.andRespond(withBadRequest());

		assertThatThrownBy(() -> kakaoOAuth2Client.fetchUserProfile("invalid-code", null))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_OAUTH2_EXCHANGE_FAILED);

		mockServer.verify();
	}
}
