package com.yakieum.domain.user.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * RedisPasswordResetTokenRepository 단위 테스트 (save, consumeUserId, delete 고아 토큰 정리 검증).
 */
@ExtendWith(MockitoExtension.class)
class RedisPasswordResetTokenRepositoryTest {

	@Mock
	private StringRedisTemplate redisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	@Test
	@DisplayName("비밀번호 재설정 토큰 저장·소비·삭제(고아 토큰 정리)가 prefix 키로 정상 동작한다")
	void saveConsumeAndDeleteWorkWithPrefixKey() {
		RedisPasswordResetTokenRepository repository = new RedisPasswordResetTokenRepository(redisTemplate);

		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
		repository.save("tok-123", 42L, Duration.ofMinutes(15));
		verify(valueOperations).set("auth:password-reset:tok-123", "42", Duration.ofMinutes(15));

		when(valueOperations.getAndDelete("auth:password-reset:tok-123")).thenReturn("42");
		assertThat(repository.consumeUserId("tok-123")).contains(42L);

		when(valueOperations.getAndDelete("auth:password-reset:bad")).thenReturn("not-a-number");
		assertThat(repository.consumeUserId("bad")).isEmpty();

		repository.delete("tok-123");
		verify(redisTemplate).delete("auth:password-reset:tok-123");
	}

	@Test
	@DisplayName("null 또는 공백 토큰으로 consumeUserId·delete 호출 시 Redis를 호출하지 않는다")
	void blankTokenIsIgnoredSafely() {
		RedisPasswordResetTokenRepository repository = new RedisPasswordResetTokenRepository(redisTemplate);

		assertThat(repository.consumeUserId(null)).isEmpty();
		assertThat(repository.consumeUserId("   ")).isEmpty();
		repository.delete(null);
		repository.delete("  ");

		verifyNoInteractions(redisTemplate);
	}
}
