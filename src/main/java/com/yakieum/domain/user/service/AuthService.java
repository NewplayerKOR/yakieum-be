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
 * 이메일 회원가입, 일반 로그인, 카카오·구글 OAuth2 소셜 로그인, Refresh Token Rotation 재발급, 로그아웃 비즈니스 로직을 처리한다.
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
	 * 신규 로컬 회원을 등록하고 기본 본인({@code SELF}) 프로필을 생성한 뒤 JWT 토큰 쌍을 발급한다.
	 * 선인증 필수 정책({@code required=true})이 활성화되었거나 클라이언트가 {@code emailVerificationToken}을 전달한 경우
	 * 사전 조회 → 이메일 중복 검사 → 원자 소비({@code GETDEL}) 순으로 2단계 검증을 수행한다.
	 *
	 * @param request 회원가입 요청 정보(이메일, 비밀번호, 이름, 선택 프로필 정보 및 이메일 인증 토큰)
	 * @return 회원·기본 프로필·Access Token 응답과 쿠키용 Refresh Token
	 * @throws BusinessException 인증 토큰 누락·불일치·만료({@code AUTH_EMAIL_VERIFICATION_INVALID}) 또는 이메일 중복({@code USER_EMAIL_DUPLICATED}) 시 발생한다
	 */
	@Transactional
	public AuthResult signup(SignupRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		String verificationToken = normalizeOptionalToken(request.emailVerificationToken());
		// 선인증이 선택 모드여도 클라이언트가 토큰을 보냈다면 위변조·이메일 불일치 검증을 강제한다.
		boolean shouldVerifyEmail = signupEmailVerificationProperties.isRequired() || verificationToken != null;

		// 1단계(사전 조회): 이메일 중복 체크 전에 토큰을 소비하지 않고 유효성·바인딩 이메일만 먼저 확인한다.
		// 중복 이메일 예외(USER_EMAIL_DUPLICATED)가 발생했을 때 1회용 토큰이 소진되는 낭비를 막기 위한 분리다.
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

		// 2단계(이메일 중복 검사): 동일 이메일의 기존 계정이 존재하는지 DB에서 확인한다.
		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new BusinessException(ErrorCode.USER_EMAIL_DUPLICATED);
		}

		// 3단계(원자 소비): 중복 검사를 통과한 직후 GETDEL로 1회용 토큰을 소비해 동일 토큰 동시 가입 경합을 차단한다.
		if (shouldVerifyEmail) {
			String consumedEmail = signupEmailVerificationRepository.consumeVerifiedEmail(verificationToken)
					.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID));
			if (!normalizedEmail.equals(consumedEmail)) {
				throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
			}
		}

		// 4단계(계정·기본 프로필 생성 및 토큰 발급): 신규 LOCAL 회원과 기본 SELF 프로필을 저장하고 JWT를 발급한다.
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
	 * 이메일과 비밀번호를 검증한 뒤 JWT 토큰 쌍과 기본 본인({@code SELF}) 프로필 ID를 반환한다.
	 * 미가입 이메일, 소셜 전용 계정({@code passwordHash == null}), 비밀번호 불일치는 모두 동일한 인증 실패 오류로 응답한다.
	 *
	 * @param request 로그인 이메일과 평문 비밀번호
	 * @return 회원·기본 프로필·Access Token 응답과 쿠키용 Refresh Token
	 * @throws BusinessException 인증 정보가 일치하지 않으면 {@code AUTH_INVALID_CREDENTIALS} 예외를 발생시킨다
	 */
	@Transactional
	public AuthResult login(LoginRequest request) {
		String normalizedEmail = normalizeEmail(request.email());

		User user = userRepository.findByEmail(normalizedEmail)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_INVALID_CREDENTIALS));

		// 소셜 전용 계정은 비밀번호 해시가 없으므로 동일 오류로 차단해 가입 경로와 계정 존재 여부 노출을 막는다.
		if (user.getPasswordHash() == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
			throw new BusinessException(ErrorCode.AUTH_INVALID_CREDENTIALS);
		}

		Long defaultProfileId = findOrCreateDefaultSelfProfileId(user);
		return issueAuthTokens(user, defaultProfileId);
	}

	/**
	 * 카카오·구글 OAuth2 인가 코드로 소셜 프로필을 조회하고, 기존 회원은 로그인하며 미가입 회원은 자동 가입 후 JWT를 발급한다.
	 * 신규 소셜 가입 시 동일 이메일의 타 가입 경로 계정이 이미 존재하면 계정 자동 병합 없이 중복 오류로 차단한다.
	 *
	 * @param providerName 경로 파라미터로 전달된 OAuth2 공급자 이름({@code kakao}, {@code google})
	 * @param request      인가 코드와 선택 Redirect URI 요청 DTO
	 * @return 신규 가입 여부({@code isNewUser})를 포함한 OAuth2 로그인 응답과 쿠키용 Refresh Token
	 * @throws BusinessException 미지원 공급자({@code COMMON_INVALID_INPUT}), 외부 교환 실패({@code AUTH_OAUTH2_EXCHANGE_FAILED}),
	 *                           이메일 충돌({@code USER_EMAIL_DUPLICATED}) 시 발생한다
	 */
	@Transactional
	public OAuth2AuthResult oauth2Login(String providerName, OAuth2LoginRequest request) {
		// 1단계: 공급자 전략 클라이언트를 선택해 인가 코드를 소셜 사용자 프로필로 교환한다.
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

		// 2단계: 기존 소셜 계정은 그대로 로그인하고, 미가입 계정은 이메일 충돌 검사 후 신규 가입과 기본 SELF 프로필을 생성한다.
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

		// 3단계: Access/Refresh Token을 발급하고 Redis에 최신 Refresh Token을 덮어쓴다.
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
	 * Refresh Token 쿠키를 검증하고 Redis 저장 토큰과 대조해 새 Access Token과 회전된(Rotation) Refresh Token을 발급한다.
	 * 제출 토큰이 저장된 최신 토큰과 다르면 이미 회전된 이전 토큰의 재사용 또는 탈취로 간주해 해당 회원의 저장 토큰까지 즉시 폐기한다.
	 *
	 * @param refreshToken HttpOnly 쿠키로 전달된 Refresh Token
	 * @return 새 Access Token 응답과 쿠키에 재설정할 회전된 Refresh Token
	 * @throws BusinessException 토큰 만료·위변조·불일치({@code AUTH_REFRESH_TOKEN_EXPIRED}) 또는 탈퇴 회원({@code USER_NOT_FOUND}) 시 발생한다
	 */
	@Transactional(readOnly = true)
	public RefreshResult refresh(String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank() || !jwtTokenProvider.validateRefreshToken(refreshToken)) {
			throw new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
		}

		Long userId = jwtTokenProvider.getUserId(refreshToken);
		String storedRefreshToken = refreshTokenRepository.findByUserId(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED));

		// Refresh Token Rotation 재사용 탐지: 저장된 최신 토큰과 다르면 탈취 의심으로 현재 활성 세션까지 즉시 폐기한다.
		if (!storedRefreshToken.equals(refreshToken)) {
			refreshTokenRepository.deleteByUserId(userId);
			throw new BusinessException(ErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
		}

		// 탈퇴 직후 남은 토큰으로 재발급되는 상황을 차단하기 위해 회원 실존 여부를 DB에서 재확인한다.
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
	 * 로그아웃 시 Redis의 Refresh Token을 즉시 삭제하고 현재 시각 이전에 발급된 기존 Access Token도 즉시 무효화한다.
	 *
	 * @param userId 로그아웃을 요청한 인증 회원 ID
	 */
	public void logout(Long userId) {
		refreshTokenRepository.deleteByUserId(userId);
		tokenRevocationService.revokeAccessTokensBeforeNow(userId);
	}

	/**
	 * 회원의 기본 본인({@code SELF}) 프로필 ID를 조회하며, 비정상 데이터로 누락된 경우 로그인 중단을 막기 위해 즉시 보정 생성한다.
	 */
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
	 * 회원가입·로그인 처리 결과(응답 본문 DTO와 HttpOnly 쿠키용 Refresh Token)를 담는 레코드다.
	 */
	public record AuthResult(
			AuthTokenResponse response,
			String refreshToken
	) {
	}

	/**
	 * OAuth2 소셜 로그인 처리 결과(응답 본문 DTO와 HttpOnly 쿠키용 Refresh Token)를 담는 레코드다.
	 */
	public record OAuth2AuthResult(
			OAuth2LoginResponse response,
			String refreshToken
	) {
	}

	/**
	 * 토큰 재발급 처리 결과(응답 본문 DTO와 회전된 HttpOnly 쿠키용 Refresh Token)를 담는 레코드다.
	 */
	public record RefreshResult(
			TokenRefreshResponse response,
			String refreshToken
	) {
	}
}
