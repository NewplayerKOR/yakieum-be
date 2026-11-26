package com.yakieum.domain.notification.service;

import com.yakieum.domain.notification.config.SchedulingTriggerProperties;
import java.time.Duration;
import java.util.OptionalLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Upstash Redis 기반 서버리스 알림 스케줄러 Smart Gate 캐시 서비스 (SRS.md 5.18절).
 * 유휴 시 DB 트랜잭션·JPA 조회 없이 다음 예정 도래 시각을 확인해 Neon DB 자동 절전을 보호하며,
 * Redis 장애 시에는 Fail-Open으로 DB 조회 경로에 진입해 복약 알림 누락을 방지한다.
 */
@Slf4j
@Service
public class SchedulerDueCacheService {

	public static final String NEXT_DUE_CACHE_KEY = "yakieum:scheduler:next-due-epoch-sec";
	public static final long MAX_CACHE_TTL_SECONDS = 21_600L;

	private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
	private final StringRedisTemplate directRedisTemplate;
	private final SchedulingTriggerProperties properties;

	@Autowired
	public SchedulerDueCacheService(
			ObjectProvider<StringRedisTemplate> redisTemplateProvider,
			SchedulingTriggerProperties properties
	) {
		this.redisTemplateProvider = redisTemplateProvider;
		this.directRedisTemplate = null;
		this.properties = properties;
	}

	/**
	 * 단위 테스트용 직접 의존성 주입 생성자.
	 */
	public SchedulerDueCacheService(
			StringRedisTemplate directRedisTemplate,
			SchedulingTriggerProperties properties
	) {
		this.redisTemplateProvider = null;
		this.directRedisTemplate = directRedisTemplate;
		this.properties = properties;
	}

	/**
	 * Smart Gate 캐시 활성화 여부를 반환한다.
	 */
	public boolean isEnabled() {
		return properties == null || properties.isDueCacheEnabled();
	}

	/**
	 * 캐시된 다음 도래 시각(Epoch Seconds)을 조회한다.
	 * 캐시 비활성화, 미스, 형식 오류 또는 Redis 장애 시 Fail-Open으로 OptionalLong.empty()를 반환한다.
	 */
	public OptionalLong findNextDueEpochSec() {
		if (!isEnabled()) {
			return OptionalLong.empty();
		}
		StringRedisTemplate redisTemplate = resolveRedisTemplate();
		if (redisTemplate == null) {
			return OptionalLong.empty();
		}
		try {
			String rawValue = redisTemplate.opsForValue().get(NEXT_DUE_CACHE_KEY);
			if (rawValue == null || rawValue.isBlank()) {
				return OptionalLong.empty();
			}
			return OptionalLong.of(Long.parseLong(rawValue.trim()));
		} catch (NumberFormatException ex) {
			log.warn("Smart Gate 캐시 값이 유효한 숫자가 아니어서 Fail-Open 처리합니다: {}", ex.getMessage());
			return OptionalLong.empty();
		} catch (RuntimeException ex) {
			log.warn("Redis Smart Gate 조회 중 오류가 발생해 Fail-Open으로 DB 점검을 진행합니다: {}", ex.getMessage());
			return OptionalLong.empty();
		}
	}

	/**
	 * 산출된 다음 도래 시각을 TTL(최대 6시간과 잔여 시간 중 최솟값)과 함께 Redis에 저장한다.
	 * 도래 시각이 null이거나 현재 이하이면 캐시를 무효화해 즉시 재점검되도록 유지한다.
	 */
	public void cacheNextDueEpochSec(Long nextDueEpochSec, long nowEpochSec) {
		if (!isEnabled()) {
			return;
		}
		if (nextDueEpochSec == null) {
			invalidate();
			return;
		}
		long remainingSeconds = nextDueEpochSec - nowEpochSec;
		if (remainingSeconds <= 0L) {
			invalidate();
			return;
		}
		long ttlSeconds = Math.min(MAX_CACHE_TTL_SECONDS, remainingSeconds);
		StringRedisTemplate redisTemplate = resolveRedisTemplate();
		if (redisTemplate == null) {
			return;
		}
		try {
			redisTemplate.opsForValue().set(
					NEXT_DUE_CACHE_KEY,
					String.valueOf(nextDueEpochSec),
					Duration.ofSeconds(ttlSeconds)
			);
		} catch (RuntimeException ex) {
			log.warn("Redis Smart Gate 캐시 갱신 중 오류가 발생했습니다(Fail-Open 유지): {}", ex.getMessage());
		}
	}

	/**
	 * 스케줄·복약·프로필·일일 생성 변경 시 Smart Gate 캐시 키를 즉시 삭제한다.
	 */
	public void invalidate() {
		if (!isEnabled()) {
			return;
		}
		StringRedisTemplate redisTemplate = resolveRedisTemplate();
		if (redisTemplate == null) {
			return;
		}
		try {
			redisTemplate.delete(NEXT_DUE_CACHE_KEY);
		} catch (RuntimeException ex) {
			log.warn("Redis Smart Gate 캐시 무효화 중 오류가 발생했습니다: {}", ex.getMessage());
		}
	}

	private StringRedisTemplate resolveRedisTemplate() {
		if (directRedisTemplate != null) {
			return directRedisTemplate;
		}
		return redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
	}
}
