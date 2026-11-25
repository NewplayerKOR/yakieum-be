package com.yakieum.domain.user.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * RedisRefreshTokenRepository 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class RedisRefreshTokenRepositoryTest {

	@Mock
	private StringRedisTemplate redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	private RedisRefreshTokenRepository refreshTokenRepository;

	@BeforeEach
	void setUp() {
		this.refreshTokenRepository = new RedisRefreshTokenRepository(redisTemplate);
	}

	@Test
	@DisplayName("Refresh Token 저장 시 auth:refresh:{userId} 키와 지정된 TTL로 Redis에 저장한다")
	void saveRefreshTokenWithTtl() {
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		Duration ttl = Duration.ofDays(14);

		refreshTokenRepository.save(10L, "sample-refresh-token", ttl);

		verify(valueOperations).set("auth:refresh:10", "sample-refresh-token", ttl);
	}

	@Test
	@DisplayName("회원 ID로 Refresh Token 조회 시 Redis 저장 값을 Optional로 반환한다")
	void findByUserIdReturnsOptionalToken() {
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		when(valueOperations.get("auth:refresh:10")).thenReturn("stored-refresh-token");

		Optional<String> result = refreshTokenRepository.findByUserId(10L);

		assertThat(result).contains("stored-refresh-token");
	}

	@Test
	@DisplayName("로그아웃 등으로 삭제 요청 시 auth:refresh:{userId} 키를 즉시 제거한다")
	void deleteByUserIdDeletesKey() {
		refreshTokenRepository.deleteByUserId(10L);

		verify(redisTemplate).delete("auth:refresh:10");
	}
}
