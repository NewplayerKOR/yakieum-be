package com.yakieum.domain.user.service;

import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.domain.profile.entity.RelationshipType;
import com.yakieum.domain.profile.repository.ProfileRepository;
import com.yakieum.domain.user.client.OAuth2Client;
import com.yakieum.domain.user.client.OAuth2UserProfile;
import com.yakieum.domain.user.config.SignupEmailVerificationProperties;
import com.yakieum.domain.user.dto.AuthTokenResponse;
import com.yakieum.domain.user.dto.LoginRequest;
import com.yakieum.domain.user.dto.OAuth2LoginRequest;
import com.yakieum.domain.user.dto.OAuth2LoginResponse;
import com.yakieum.domain.user.dto.SignupRequest;
import com.yakieum.domain.user.dto.TokenRefreshResponse;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.domain.user.repository.SignupEmailVerificationRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import com.yakieum.global.security.JwtProperties;
import com.yakieum.global.security.JwtTokenProvider;
import com.yakieum.global.security.TokenRevocationService;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이메일 회원가입, 로그인, OAuth2 소셜 로그인, 토큰 재발급(Rotation), 로그아웃 비즈니스 로직을 처리하는 서비스.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

	private final UserRepository userRepository;
	private final ProfileRepository profileRepository;
	private final RefreshTokenRepository refreshTokenRepository;
	private final TokenRevocationService tokenRevocationService;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenProvider jwtTokenProvider;
	private final JwtProperties jwtProperties;
	private final List<OAuth2Client> oauth2Clients;
	private final SignupEmailVerificationProperties signupEmailVerificationProperties;
	private final SignupEmailVerificationRepository signupEmailVerificationRepository;

	/**
	 * 신규 회원을 등록하고 기본 본인(SELF) 프로필을 생성한 뒤 JWT 토큰 쌍을 발급한다.
	 */
	@Transactional
	public AuthResult signup(SignupRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		String verificationToken = normalizeOptionalToken(request.emailVerificationToken());
		boolean shouldVerifyEmail = signupEmailVerificationProperties.isRequired() || verificationToken != null;

		if (shouldVerifyEmail) {
			if (verificationToken == null) {
				throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
			}
			String preCheckedEmail = signupEmailVerificationRepository.findVerifiedEmail(verificationToken)
					.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID));
			if (!normalizedEmail.equals(preCheckedEmail)) {
				throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
			}
		}

		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new BusinessException(ErrorCode.USER_EMAIL_DUPLICATED);
		}

		if (shouldVerifyEmail) {
			String consumedEmail = signupEmailVerificationRepository.consumeVerifiedEmail(verificationToken)
					.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID));
			if (!normalizedEmail.equals(consumedEmail)) {
				throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
			}
		}

		User user = User.builder()
				.email(normalizedEmail)
				.passwordHash(passwordEncoder.encode(request.password()))
				.name(request.name().trim())
				.authProvider(AuthProvider.LOCAL)
				.build();
		User savedUser = userRepository.save(user);

		Profile defaultProfile = Profile.builder()
				.ownerUser(savedUser)
				.name(savedUser.getName())
				.relationship(RelationshipType.SELF)
				.birthDate(request.birthDate())
				.gender(request.gender())
				.build();
		Profile savedProfile = profileRepository.save(defaultProfile);

		return issueAuthTokens(savedUser, savedProfile.getId());
	}

	/**
	 * 이메일과 비밀번호를 검증한 뒤 JWT 토큰 쌍과 기본 본인(SELF) 프로필 ID를 반환한다.
	 */
	@Transactional
	public AuthResult login(LoginRequest request) {
		String normalizedEmail = normalizeEmail(request.email());

		User user = userRepository.findByEmail(normalizedEmail)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_INVALID_CREDENTIALS));

		if (user.getPasswordHash() == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
			throw new BusinessException(ErrorCode.AUTH_INVALID_CREDENTIALS);
		}

		Long defaultProfileId = findOrCreateDefaultSelfProfileId(user);
		return issueAuthTokens(user, defaultProfileId);
	}

	/**
	 * 카카오/구글 OAuth2 인가 코드로 소셜 프로필을 조회하고, 미가입 회원은 자동 가입(기본 SELF 프로필 생성) 후 JWT를 발급한다.
	 */
	@Transactional
	public OAuth2AuthResult oauth2Login(String providerName, OAuth2LoginRequest request) {
		AuthProvider provider = parseOAuth2Provider(providerName);
		OAuth2Client client = resolveOAuth2Client(provider);
		OAuth2UserProfile socialProfile = client.fetchUserProfile(
				request.authorizationCode(),
				request.redirectUri()
		);

		String normalizedEmail = normalizeEmail(socialProfile.email());
		Optional<User> existingUserOpt = userRepository.findByAuthProviderAndProviderId(
				provider,
				socialProfile.providerId()
		);

		User user;
		Long defaultProfileId;
		boolean isNewUser;

		if (existingUserOpt.isPresent()) {
			user = existingUserOpt.get();
			defaultProfileId = findOrCreateDefaultSelfProfileId(user);
			isNewUser = false;
		} else {
			if (userRepository.existsByEmail(normalizedEmail)) {
				throw new BusinessException(ErrorCode.USER_EMAIL_DUPLICATED);
			}

			User newUser = User.builder()
					.email(normalizedEmail)
					.name(socialProfile.name().trim())
					.authProvider(provider)
					.providerId(socialProfile.providerId())
					.build();
			user = userRepository.save(newUser);

			Profile defaultProfile = Profile.builder()
					.ownerUser(user)
					.name(user.getName())
					.relationship(RelationshipType.SELF)
					.build();
			defaultProfileId = profileRepository.save(defaultProfile).getId();
			isNewUser = true;
		}

		String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
		String refreshToken = jwtTokenProvider.createRefreshToken(user.getId());

		refreshTokenRepository.save(
				user.getId(),
				refreshToken,
				Duration.ofMillis(jwtProperties.refreshExpirationMs())
		);

		OAuth2LoginResponse response = new OAuth2LoginResponse(
				user.getId(),
				user.getEmail(),
				user.getName(),
				user.getAuthProvider(),
				isNewUser,
				defaultProfileId,
				accessToken,
				jwtTokenProvider.getAccessExpirationSeconds()
		);
		return new OAuth2AuthResult(response, refreshToken);
	}

	/**
	 * Refresh Token 쿠키를 검증하고 Redis 저장 토큰과 대조하여 새 Access Token과 회전된 Refresh Token을 발급한다.
	 */
	@Transactional(readOnly = true)
	public RefreshResult refresh(String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank() || !jwtTokenProvider.validateRefreshToken(refreshToken)) {
			throw new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
		}

		Long userId = jwtTokenProvider.getUserId(refreshToken);
		String storedRefreshToken = refreshTokenRepository.findByUserId(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED));

		if (!storedRefreshToken.equals(refreshToken)) {
			refreshTokenRepository.deleteByUserId(userId);
			throw new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
		}

		User user = userRepository.findById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

		String newAccessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
		String newRefreshToken = jwtTokenProvider.createRefreshToken(user.getId());

		refreshTokenRepository.save(
				user.getId(),
				newRefreshToken,
				Duration.ofMillis(jwtProperties.refreshExpirationMs())
		);

		TokenRefreshResponse response = new TokenRefreshResponse(
				newAccessToken,
				jwtTokenProvider.getAccessExpirationSeconds()
		);
		return new RefreshResult(response, newRefreshToken);
	}

	/**
	 * 로그아웃 시 Redis에 저장된 회원의 Refresh Token을 즉시 삭제하고 기존 Access Token도 즉시 무효화한다.
	 */
	public void logout(Long userId) {
		refreshTokenRepository.deleteByUserId(userId);
		tokenRevocationService.revokeAccessTokensBeforeNow(userId);
	}

	private Long findOrCreateDefaultSelfProfileId(User user) {
		return profileRepository
				.findFirstByOwnerUserIdAndRelationshipOrderByIdAsc(user.getId(), RelationshipType.SELF)
				.map(Profile::getId)
				.orElseGet(() -> {
					Profile fallbackSelfProfile = profileRepository.save(
							Profile.builder()
									.ownerUser(user)
									.name(user.getName())
									.relationship(RelationshipType.SELF)
									.build()
					);
					return fallbackSelfProfile.getId();
				});
	}

	private AuthProvider parseOAuth2Provider(String providerName) {
		if (providerName == null || providerName.isBlank()) {
			throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT);
		}
		return switch (providerName.trim().toUpperCase(Locale.ROOT)) {
			case "KAKAO" -> AuthProvider.KAKAO;
			case "GOOGLE" -> AuthProvider.GOOGLE;
			default -> throw new BusinessException(ErrorCode.COMMON_INVALID_INPUT);
		};
	}

	private OAuth2Client resolveOAuth2Client(AuthProvider provider) {
		return oauth2Clients.stream()
				.filter(client -> client.provider() == provider)
				.findFirst()
				.orElseThrow(() -> new BusinessException(ErrorCode.COMMON_INVALID_INPUT));
	}

	private AuthResult issueAuthTokens(User user, Long defaultProfileId) {
		String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getEmail());
		String refreshToken = jwtTokenProvider.createRefreshToken(user.getId());

		refreshTokenRepository.save(
				user.getId(),
				refreshToken,
				Duration.ofMillis(jwtProperties.refreshExpirationMs())
		);

		AuthTokenResponse response = new AuthTokenResponse(
				user.getId(),
				user.getEmail(),
				user.getName(),
				defaultProfileId,
				accessToken,
				jwtTokenProvider.getAccessExpirationSeconds()
		);
		return new AuthResult(response, refreshToken);
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private String normalizeOptionalToken(String token) {
		if (token == null || token.isBlank()) {
			return null;
		}
		return token.trim();
	}

	/**
	 * 회원가입/로그인 처리 결과(응답 본문 DTO + 쿠키용 Refresh Token)를 담는 내부 레코드.
	 */
	public record AuthResult(
			AuthTokenResponse response,
			String refreshToken
	) {
	}

	/**
	 * OAuth2 소셜 로그인 처리 결과(응답 본문 DTO + 쿠키용 Refresh Token)를 담는 내부 레코드.
	 */
	public record OAuth2AuthResult(
			OAuth2LoginResponse response,
			String refreshToken
	) {
	}

	/**
	 * 토큰 재발급 처리 결과(응답 본문 DTO + 회전된 쿠키용 Refresh Token)를 담는 내부 레코드.
	 */
	public record RefreshResult(
			TokenRefreshResponse response,
			String refreshToken
	) {
	}
}
