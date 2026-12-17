package com.yakieum.global.security;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Redis 고정 윈도우 카운터({@code INCR} + {@code EXPIRE})로 분산 환경의 요청 횟수를 제어한다.
 * {@link RateLimitFilter}가 호출하며, Redis 연결 장애나 응답 누락 시에도 정상 트래픽이 중단되지 않도록
 * 가용성 우선 Fail-Open 정책으로 요청을 허용한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisRateLimiter {

	private final StringRedisTemplate stringRedisTemplate;

	/**
	 * 지정된 Rate Limit 키의 요청 카운터를 1 증가시키고 허용 여부와 잔여 횟수를 판정한다.
	 * 첫 요청({@code currentCount == 1})에서 윈도우 TTL을 설정하며, Redis 오류 시 Fail-Open으로 허용 결과를 반환한다.
	 *
	 * @param key           Rate Limit 대상 식별 Redis 키 (null 또는 공백 시 검사 생략 후 허용)
	 * @param maxRequests   윈도우 내 최대 허용 요청 수 (0 이하 시 검사 생략 후 허용)
	 * @param windowSeconds 고정 윈도우 만료 시간 (초 단위, 0 이하 시 검사 생략 후 허용)
	 * @return 허용 여부, 한도, 잔여 횟수, 재시도 대기 시간({@code Retry-After})을 담은 {@link RateLimitDecision}
	 */
	public RateLimitDecision checkAndConsume(String key, int maxRequests, long windowSeconds) {
		if (key == null || key.isBlank() || maxRequests <= 0 || windowSeconds <= 0) {
			return RateLimitDecision.allowed(maxRequests, maxRequests);
		}
		try {
			Long currentCount = stringRedisTemplate.opsForValue().increment(key);
			if (currentCount == null) {
				return RateLimitDecision.allowed(maxRequests, maxRequests);
			}

			// 새 윈도우가 시작된 첫 증가 시점에만 TTL을 부여해 고정 윈도우 만료를 유지한다.
			if (currentCount == 1L) {
				stringRedisTemplate.expire(key, Duration.ofSeconds(windowSeconds));
			}

			if (currentCount > maxRequests) {
				// 잔여 TTL을 조회하지 못하거나 만료 직전이면 전체 윈도우 길이를 Retry-After 폴백으로 사용한다.
				Long ttlSeconds = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
				long retryAfter = (ttlSeconds != null && ttlSeconds > 0) ? ttlSeconds : windowSeconds;
				return RateLimitDecision.rejected(maxRequests, retryAfter);
			}

			long remaining = Math.max(0L, maxRequests - currentCount);
			return RateLimitDecision.allowed(maxRequests, remaining);
		} catch (RuntimeException e) {
			// Redis 장애가 전체 로그인·검색 API 장애로 번지지 않도록 Fail-Open 정책으로 요청을 통과시킨다.
			log.warn("Redis Rate Limit 조회/증가에 실패해 Fail-Open(허용) 정책을 적용합니다(key={}): {}",
					key, e.getMessage());
			return RateLimitDecision.allowed(maxRequests, maxRequests);
		}
	}

	/**
	 * 단건 Rate Limit 판정 결과와 HTTP 응답 헤더 계산 값을 표현한다.
	 *
	 * @param allowed           요청 허용 여부
	 * @param limit             윈도우 내 최대 허용 요청 수
	 * @param remaining         현재 윈도우의 잔여 허용 횟수
	 * @param retryAfterSeconds 차단 시 클라이언트가 재시도까지 대기할 시간 (초, 허용 시 0)
	 */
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
