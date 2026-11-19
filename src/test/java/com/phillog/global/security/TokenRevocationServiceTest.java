package com.phillog.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * TokenRevocationService(user:token-valid-after:{userId}) 단위 테스트.
 */
class TokenRevocationServiceTest {

	private static final String TEST_SECRET = "test_secret_key_with_at_least_32_bytes_for_hmac_sha256_signing";

	private StringRedisTemplate stringRedisTemplate;
	private ValueOperations<String, String> valueOperations;
	private JwtProperties jwtProperties;
	private JwtTokenProvider jwtTokenProvider;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		stringRedisTemplate = mock(StringRedisTemplate.class);
		valueOperations = mock(ValueOperations.class);
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
		jwtProperties = new JwtProperties(TEST_SECRET, 3_600_000L, 1_209_600_000L, false);
		jwtTokenProvider = new JwtTokenProvider(jwtProperties);
	}

	@Test
	@DisplayName("revokeAccessTokensBeforeNow 호출 시 user:token-valid-after:{userId} 키에 Access Token TTL로 타임스탬프를 저장한다")
	void revokeStoresTimestampWithAccessTokenTtl() {
		TokenRevocationService service = new TokenRevocationService(
				stringRedisTemplate,
				jwtProperties,
				jwtTokenProvider,
				new TokenRevocationProperties(true)
		);

		service.revokeAccessTokensBeforeNow(42L);

		ArgumentCaptor<String> valueCaptor = ArgumentCaptor.forClass(String.class);
		verify(valueOperations).set(
				eq("user:token-valid-after:42"),
				valueCaptor.capture(),
				eq(Duration.ofMillis(3_600_000L))
		);
		assertThat(Long.parseLong(valueCaptor.getValue())).isPositive();
	}

	@Test
	@DisplayName("발급 시각이 무효화 기준 시각 이하이면 차단(true), 이후이면 허용(false)한다")
	void isAccessTokenRevokedComparesIssuedAtAgainstValidAfter() {
		TokenRevocationService service = new TokenRevocationService(
				stringRedisTemplate,
				jwtProperties,
				jwtTokenProvider,
				new TokenRevocationProperties(true)
		);

		when(valueOperations.get("user:token-valid-after:10")).thenReturn("1795074900500");

		assertThat(service.isAccessTokenRevoked(10L, 1_795_074_900_499L)).isTrue();
		assertThat(service.isAccessTokenRevoked(10L, 1_795_074_900_500L)).isTrue();
		assertThat(service.isAccessTokenRevoked(10L, 1_795_074_900_501L)).isFalse();
	}

	@Test
	@DisplayName("Redis 조회 장애 시 failOpen=true이면 허용(false), failOpen=false이면 차단(true)한다")
	void redisFailureFollowsConfiguredFailOpenPolicy() {
		when(valueOperations.get("user:token-valid-after:7"))
				.thenThrow(new RedisConnectionFailureException("Redis down"));

		TokenRevocationService failOpenService = new TokenRevocationService(
				stringRedisTemplate,
				jwtProperties,
				jwtTokenProvider,
				new TokenRevocationProperties(true)
		);
		TokenRevocationService failClosedService = new TokenRevocationService(
				stringRedisTemplate,
				jwtProperties,
				jwtTokenProvider,
				new TokenRevocationProperties(false)
		);

		assertThat(failOpenService.isAccessTokenRevoked(7L, System.currentTimeMillis())).isFalse();
		assertThat(failClosedService.isAccessTokenRevoked(7L, System.currentTimeMillis())).isTrue();
	}
}
