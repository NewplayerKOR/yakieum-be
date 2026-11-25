package com.yakieum.global.security;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 고정 윈도우 카운터(INCR + EXPIRE) 기반 분산 Rate Limiter.
 * Redis 연결 장애 또는 미초기화 응답 시 가용성 우선 Fail-Open 정책으로 요청을 허용한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisRateLimiter {

	private final StringRedisTemplate stringRedisTemplate;

	public RateLimitDecision checkAndConsume(String key, int maxRequests, long windowSeconds) {
		if (key == null || key.isBlank() || maxRequests <= 0 || windowSeconds <= 0) {
			return RateLimitDecision.allowed(maxRequests, maxRequests);
		}
		try {
			Long currentCount = stringRedisTemplate.opsForValue().increment(key);
			if (currentCount == null) {
				return RateLimitDecision.allowed(maxRequests, maxRequests);
			}

			if (currentCount == 1L) {
				stringRedisTemplate.expire(key, Duration.ofSeconds(windowSeconds));
			}

			if (currentCount > maxRequests) {
				Long ttlSeconds = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
				long retryAfter = (ttlSeconds != null && ttlSeconds > 0) ? ttlSeconds : windowSeconds;
				return RateLimitDecision.rejected(maxRequests, retryAfter);
			}

			long remaining = Math.max(0L, maxRequests - currentCount);
			return RateLimitDecision.allowed(maxRequests, remaining);
		} catch (RuntimeException e) {
			log.warn("Redis Rate Limit 조회/증가에 실패해 Fail-Open(허용) 정책을 적용합니다(key={}): {}",
					key, e.getMessage());
			return RateLimitDecision.allowed(maxRequests, maxRequests);
		}
	}

	public record RateLimitDecision(
			boolean allowed,
			long limit,
			long remaining,
			long retryAfterSeconds
	) {

		public static RateLimitDecision allowed(long limit, long remaining) {
			return new RateLimitDecision(true, limit, remaining, 0L);
		}

		public static RateLimitDecision rejected(long limit, long retryAfterSeconds) {
			return new RateLimitDecision(false, limit, 0L, retryAfterSeconds);
		}
	}
}
