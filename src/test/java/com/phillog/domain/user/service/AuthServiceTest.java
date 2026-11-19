package com.phillog.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.profile.entity.Gender;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.domain.profile.entity.RelationshipType;
import com.phillog.domain.profile.repository.ProfileRepository;
import com.phillog.domain.user.client.OAuth2Client;
import com.phillog.domain.user.client.OAuth2UserProfile;
import com.phillog.domain.user.dto.LoginRequest;
import com.phillog.domain.user.dto.OAuth2LoginRequest;
import com.phillog.domain.user.dto.SignupRequest;
import com.phillog.domain.user.entity.AuthProvider;
import com.phillog.domain.user.entity.User;
import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.domain.user.repository.UserRepository;
import com.phillog.domain.user.service.AuthService.AuthResult;
import com.phillog.domain.user.service.AuthService.OAuth2AuthResult;
import com.phillog.domain.user.service.AuthService.RefreshResult;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import com.phillog.global.security.JwtProperties;
import com.phillog.global.security.JwtTokenProvider;
import com.phillog.global.security.TokenRevocationService;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * AuthService 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

	private static final String TEST_SECRET = "test_secret_key_with_at_least_32_bytes_for_hmac_sha256_signing";

	@Mock
	private UserRepository userRepository;

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private RefreshTokenRepository refreshTokenRepository;

	@Mock
	private TokenRevocationService tokenRevocationService;

	@Mock
	private OAuth2Client kakaoOAuth2Client;

	@Mock
	private OAuth2Client googleOAuth2Client;

	private PasswordEncoder passwordEncoder;
	private JwtTokenProvider jwtTokenProvider;
	private JwtProperties jwtProperties;
	private AuthService authService;

	@BeforeEach
	void setUp() {
		this.passwordEncoder = new BCryptPasswordEncoder();
		this.jwtProperties = new JwtProperties(TEST_SECRET, 3_600_000L, 1_209_600_000L, false);
		this.jwtTokenProvider = new JwtTokenProvider(jwtProperties);

		lenient().when(kakaoOAuth2Client.provider()).thenReturn(AuthProvider.KAKAO);
		lenient().when(googleOAuth2Client.provider()).thenReturn(AuthProvider.GOOGLE);

		this.authService = new AuthService(
				userRepository,
				profileRepository,
				refreshTokenRepository,
				tokenRevocationService,
				passwordEncoder,
				jwtTokenProvider,
				jwtProperties,
				List.of(kakaoOAuth2Client, googleOAuth2Client)
		);
	}

	@Test
	@DisplayName("이메일 회원가입 시 비밀번호를 해싱하여 User와 기본 SELF Profile을 생성하고 토큰을 발급한다")
	void signupCreatesUserAndDefaultSelfProfile() {
		SignupRequest request = new SignupRequest(
				"User@Phillog.com",
				"Password123!",
				"홍길동",
				LocalDate.of(1990, 5, 15),
				Gender.MALE
		);

		when(userRepository.existsByEmail("user@phillog.com")).thenReturn(false);
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
			User saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 1L);
			return saved;
		});
		when(profileRepository.save(any(Profile.class))).thenAnswer(invocation -> {
			Profile saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 10L);
			return saved;
		});

		AuthResult result = authService.signup(request);

		assertThat(result.response().userId()).isEqualTo(1L);
		assertThat(result.response().email()).isEqualTo("user@phillog.com");
		assertThat(result.response().name()).isEqualTo("홍길동");
		assertThat(result.response().defaultProfileId()).isEqualTo(10L);
		assertThat(result.response().accessToken()).isNotBlank();
		assertThat(result.response().accessTokenExpiresIn()).isEqualTo(3600L);
		assertThat(result.refreshToken()).isNotBlank();

		ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
		verify(userRepository).save(userCaptor.capture());
		User capturedUser = userCaptor.getValue();
		assertThat(capturedUser.getAuthProvider()).isEqualTo(AuthProvider.LOCAL);
		assertThat(passwordEncoder.matches("Password123!", capturedUser.getPasswordHash())).isTrue();

		ArgumentCaptor<Profile> profileCaptor = ArgumentCaptor.forClass(Profile.class);
		verify(profileRepository).save(profileCaptor.capture());
		Profile capturedProfile = profileCaptor.getValue();
		assertThat(capturedProfile.getRelationship()).isEqualTo(RelationshipType.SELF);
		assertThat(capturedProfile.getName()).isEqualTo("홍길동");
		assertThat(capturedProfile.getBirthDate()).isEqualTo(LocalDate.of(1990, 5, 15));
		assertThat(capturedProfile.getGender()).isEqualTo(Gender.MALE);

		verify(refreshTokenRepository).save(eq(1L), eq(result.refreshToken()), eq(Duration.ofMillis(1_209_600_000L)));
	}

	@Test
	@DisplayName("이미 가입된 이메일로 회원가입 요청 시 USER_EMAIL_DUPLICATED(409) 예외가 발생한다")
	void signupWithDuplicateEmailThrowsException() {
		SignupRequest request = new SignupRequest(
				"duplicate@phillog.com",
				"Password123!",
				"홍길동",
				null,
				null
		);
		when(userRepository.existsByEmail("duplicate@phillog.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.signup(request))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_EMAIL_DUPLICATED);

		verify(userRepository, never()).save(any());
	}

	@Test
	@DisplayName("올바른 이메일과 비밀번호로 로그인 시 토큰 쌍과 기본 SELF 프로필 ID를 반환한다")
	void loginSuccess() {
		User user = User.builder()
				.email("user@phillog.com")
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		Profile selfProfile = Profile.builder()
				.ownerUser(user)
				.name("홍길동")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(selfProfile, "id", 10L);

		when(userRepository.findByEmail("user@phillog.com")).thenReturn(Optional.of(user));
		when(profileRepository.findFirstByOwnerUserIdAndRelationshipOrderByIdAsc(1L, RelationshipType.SELF))
				.thenReturn(Optional.of(selfProfile));

		AuthResult result = authService.login(new LoginRequest("user@phillog.com", "Password123!"));

		assertThat(result.response().userId()).isEqualTo(1L);
		assertThat(result.response().defaultProfileId()).isEqualTo(10L);
		assertThat(jwtTokenProvider.validateAccessToken(result.response().accessToken())).isTrue();
		assertThat(jwtTokenProvider.validateRefreshToken(result.refreshToken())).isTrue();
	}

	@Test
	@DisplayName("비밀번호가 일치하지 않으면 AUTH_INVALID_CREDENTIALS(401) 예외가 발생한다")
	void loginWithWrongPasswordThrowsException() {
		User user = User.builder()
				.email("user@phillog.com")
				.passwordHash(passwordEncoder.encode("Password123!"))
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		when(userRepository.findByEmail("user@phillog.com")).thenReturn(Optional.of(user));

		assertThatThrownBy(() -> authService.login(new LoginRequest("user@phillog.com", "WrongPassword!")))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_INVALID_CREDENTIALS);
	}

	@Test
	@DisplayName("최초 카카오 OAuth2 로그인 시 신규 User와 기본 SELF Profile을 자동 생성하고 isNewUser=true를 반환한다")
	void oauth2LoginNewUserCreatesUserAndSelfProfile() {
		OAuth2UserProfile socialProfile = new OAuth2UserProfile(
				AuthProvider.KAKAO,
				"kakao-999",
				"kakao_user@kakao.com",
				"김보호"
		);
		when(kakaoOAuth2Client.fetchUserProfile("auth-code-1", "http://localhost:3000/auth/callback/kakao"))
				.thenReturn(socialProfile);
		when(userRepository.findByAuthProviderAndProviderId(AuthProvider.KAKAO, "kakao-999"))
				.thenReturn(Optional.empty());
		when(userRepository.existsByEmail("kakao_user@kakao.com")).thenReturn(false);
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
			User saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 2L);
			return saved;
		});
		when(profileRepository.save(any(Profile.class))).thenAnswer(invocation -> {
			Profile saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 11L);
			return saved;
		});

		OAuth2AuthResult result = authService.oauth2Login(
				"kakao",
				new OAuth2LoginRequest("auth-code-1", "http://localhost:3000/auth/callback/kakao")
		);

		assertThat(result.response().userId()).isEqualTo(2L);
		assertThat(result.response().email()).isEqualTo("kakao_user@kakao.com");
		assertThat(result.response().name()).isEqualTo("김보호");
		assertThat(result.response().authProvider()).isEqualTo(AuthProvider.KAKAO);
		assertThat(result.response().isNewUser()).isTrue();
		assertThat(result.response().defaultProfileId()).isEqualTo(11L);
		assertThat(result.response().accessToken()).isNotBlank();
		assertThat(result.refreshToken()).isNotBlank();
	}

	@Test
	@DisplayName("기존 구글 OAuth2 회원 로그인 시 신규 가입 없이 기존 회원 정보와 isNewUser=false를 반환한다")
	void oauth2LoginExistingUserReturnsExistingProfile() {
		User existingUser = User.builder()
				.email("google_user@gmail.com")
				.name("이보호")
				.authProvider(AuthProvider.GOOGLE)
				.providerId("google-sub-123")
				.build();
		ReflectionTestUtils.setField(existingUser, "id", 3L);

		Profile selfProfile = Profile.builder()
				.ownerUser(existingUser)
				.name("이보호")
				.relationship(RelationshipType.SELF)
				.build();
		ReflectionTestUtils.setField(selfProfile, "id", 15L);

		when(googleOAuth2Client.fetchUserProfile("google-code", null))
				.thenReturn(new OAuth2UserProfile(AuthProvider.GOOGLE, "google-sub-123", "google_user@gmail.com", "이보호"));
		when(userRepository.findByAuthProviderAndProviderId(AuthProvider.GOOGLE, "google-sub-123"))
				.thenReturn(Optional.of(existingUser));
		when(profileRepository.findFirstByOwnerUserIdAndRelationshipOrderByIdAsc(3L, RelationshipType.SELF))
				.thenReturn(Optional.of(selfProfile));

		OAuth2AuthResult result = authService.oauth2Login(
				"GOOGLE",
				new OAuth2LoginRequest("google-code", null)
		);

		assertThat(result.response().userId()).isEqualTo(3L);
		assertThat(result.response().authProvider()).isEqualTo(AuthProvider.GOOGLE);
		assertThat(result.response().isNewUser()).isFalse();
		assertThat(result.response().defaultProfileId()).isEqualTo(15L);
		verify(userRepository, never()).save(any());
	}

	@Test
	@DisplayName("지원하지 않는 OAuth2 provider 요청 시 COMMON_INVALID_INPUT(400) 예외가 발생한다")
	void oauth2LoginUnsupportedProviderThrowsException() {
		assertThatThrownBy(() -> authService.oauth2Login("github", new OAuth2LoginRequest("code", null)))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	@Test
	@DisplayName("유효한 Refresh Token으로 재발급 요청 시 새 Access/Refresh 토큰을 발급하고 Redis 토큰을 회전(Rotation)한다")
	void refreshRotatesTokens() {
		User user = User.builder()
				.email("user@phillog.com")
				.name("홍길동")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(user, "id", 1L);

		String oldRefreshToken = jwtTokenProvider.createRefreshToken(1L);
		when(refreshTokenRepository.findByUserId(1L)).thenReturn(Optional.of(oldRefreshToken));
		when(userRepository.findById(1L)).thenReturn(Optional.of(user));

		RefreshResult result = authService.refresh(oldRefreshToken);

		assertThat(result.response().accessToken()).isNotBlank();
		assertThat(result.response().accessTokenExpiresIn()).isEqualTo(3600L);
		assertThat(result.refreshToken()).isNotBlank().isNotEqualTo(oldRefreshToken);
		verify(refreshTokenRepository).save(eq(1L), eq(result.refreshToken()), any(Duration.class));
	}

	@Test
	@DisplayName("Redis에 저장된 Refresh Token과 일치하지 않으면 탈취로 간주하여 Redis 토큰을 폐기하고 401 예외를 던진다")
	void refreshWithMismatchedTokenDeletesStoredTokenAndThrowsException() {
		String presentedToken = jwtTokenProvider.createRefreshToken(1L);
		String storedToken = jwtTokenProvider.createRefreshToken(1L);

		when(refreshTokenRepository.findByUserId(1L)).thenReturn(Optional.of(storedToken));

		assertThatThrownBy(() -> authService.refresh(presentedToken))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);

		verify(refreshTokenRepository).deleteByUserId(1L);
	}

	@Test
	@DisplayName("로그아웃 시 Redis에서 해당 회원의 Refresh Token을 즉시 삭제하고 기존 Access Token을 무효화한다")
	void logoutDeletesRefreshToken() {
		authService.logout(1L);

		verify(refreshTokenRepository).deleteByUserId(1L);
		verify(tokenRevocationService).revokeAccessTokensBeforeNow(1L);
	}
}
