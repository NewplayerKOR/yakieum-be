package com.yakieum.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * JwtTokenProvider 단위 테스트.
 */
class JwtTokenProviderTest {

	private static final String TEST_SECRET = "test_secret_key_with_at_least_32_bytes_for_hmac_sha256_signing";
	private static final long ACCESS_EXPIRATION_MS = 3_600_000L;
	private static final long REFRESH_EXPIRATION_MS = 1_209_600_000L;

	private JwtTokenProvider jwtTokenProvider;

	@BeforeEach
	void setUp() {
		JwtProperties properties = new JwtProperties(
				TEST_SECRET,
				ACCESS_EXPIRATION_MS,
				REFRESH_EXPIRATION_MS,
				false
		);
		this.jwtTokenProvider = new JwtTokenProvider(properties);
	}

	@Test
	@DisplayName("Access Token을 발급하면 유효성 검증을 통과하고 CustomUserPrincipal 정보를 정확히 추출한다")
	void createAndValidateAccessToken() {
		String accessToken = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");

		assertThat(jwtTokenProvider.validateAccessToken(accessToken)).isTrue();
		assertThat(jwtTokenProvider.validateRefreshToken(accessToken)).isFalse();

		CustomUserPrincipal principal = jwtTokenProvider.getUserPrincipal(accessToken);
		assertThat(principal.userId()).isEqualTo(1L);
		assertThat(principal.email()).isEqualTo("user@yakieum.com");
		assertThat(principal.getName()).isEqualTo("1");
		assertThat(jwtTokenProvider.getAccessExpirationSeconds()).isEqualTo(3600L);
	}

	@Test
	@DisplayName("Refresh Token을 발급하면 REFRESH 타입 검증을 통과하고 ACCESS 타입 검증은 거부한다")
	void createAndValidateRefreshToken() {
		String refreshToken = jwtTokenProvider.createRefreshToken(42L);

		assertThat(jwtTokenProvider.validateRefreshToken(refreshToken)).isTrue();
		assertThat(jwtTokenProvider.validateAccessToken(refreshToken)).isFalse();
		assertThat(jwtTokenProvider.getUserId(refreshToken)).isEqualTo(42L);
		assertThat(jwtTokenProvider.getRefreshExpirationSeconds()).isEqualTo(1_209_600L);
	}

	@Test
	@DisplayName("만료된 토큰이나 변조된 서명 토큰은 유효성 검증에 실패한다")
	void expiredOrTamperedTokenFailsValidation() {
		JwtTokenProvider expiredProvider = new JwtTokenProvider(
				new JwtProperties(TEST_SECRET, -1000L, -1000L, false)
		);
		String expiredAccess = expiredProvider.createAccessToken(1L, "expired@yakieum.com");
		String expiredRefresh = expiredProvider.createRefreshToken(1L);

		assertThat(jwtTokenProvider.validateAccessToken(expiredAccess)).isFalse();
		assertThat(jwtTokenProvider.validateRefreshToken(expiredRefresh)).isFalse();

		String validAccess = jwtTokenProvider.createAccessToken(1L, "user@yakieum.com");
		String tamperedAccess = validAccess + "tampered";
		assertThat(jwtTokenProvider.validateAccessToken(tamperedAccess)).isFalse();
		assertThat(jwtTokenProvider.validateAccessToken(null)).isFalse();
		assertThat(jwtTokenProvider.validateAccessToken("   ")).isFalse();
	}
}
