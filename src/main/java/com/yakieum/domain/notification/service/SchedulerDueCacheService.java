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
 * Upstash Redis 기반 서버리스 알림 스케줄러 Smart Gate 캐시 서비스이다 (SRS.md 5.18절).
 *
 * <p>Cloud Scheduler가 매 1분 {@code /api/internal/scheduler/tick}을 호출할 때, 다음 예정 알림이나
 * 미복용 판정 마감 시각 전이라면 DB 트랜잭션과 JPA 조회 없이 Redis 조회만으로 즉시 건너뛰어
 * Neon PostgreSQL의 불필요한 깨움(Wake-up)을 차단하고 서버리스 자동 절전(Scale-to-Zero)을 보호한다.
 * 반면 Redis 장애·캐시 미스·값 손상 시에는 항상 Fail-Open으로 DB 조회 경로에 진입해 복약 알림 누락을 방지한다.
 */
@Slf4j
@Service
public class SchedulerDueCacheService {

	// 다음 예정 알림·미복용 마감 시각(Epoch Seconds)을 보관하는 Smart Gate Redis 키이다.
	public static final String NEXT_DUE_CACHE_KEY = "yakieum:scheduler:next-due-epoch-sec";
	// 캐시 무효화 이벤트가 유실되더라도 주기적으로 DB를 재동기화하도록 두는 최대 TTL 상한(6시간)이다.
	public static final long MAX_CACHE_TTL_SECONDS = 21_600L;

	private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
	private final StringRedisTemplate directRedisTemplate;
	private final SchedulingTriggerProperties properties;

	/**
	 * 운영·통합 컨텍스트용 생성자이다.
	 * Redis 빈이 제외된 슬라이스 테스트에서도 Fail-Open으로 안전하게 기동하도록 {@link ObjectProvider}로 지연 조회한다.
	 */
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
	 * 단위 테스트에서 {@link StringRedisTemplate}을 직접 주입하기 위한 생성자이다.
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
	 *
	 * @return 설정이 비어 있거나 활성화되어 있으면 {@code true}
	 */
	public boolean isEnabled() {
		return properties == null || properties.isDueCacheEnabled();
	}

	/**
	 * Redis에 캐시된 다음 도래 시각(Epoch Seconds)을 조회한다.
	 *
	 * <p>캐시가 비활성화되었거나 미스, 숫자 형식 오류, Redis 예외가 발생하면
	 * Fail-Open 정책에 따라 {@link OptionalLong#empty()}를 반환해 호출자가 DB 점검을 수행하도록 유도한다.
	 *
	 * @return 유효한 다음 도래 시각(Epoch Seconds), 조회 불가 시 {@link OptionalLong#empty()}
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
	 * 산출된 다음 도래 시각을 잔여 시간과 최대 상한(6시간) 중 최솟값 TTL과 함께 Redis에 저장한다.
	 *
	 * <p>도래 시각이 {@code null}이거나 이미 현재 시각 이하이면 캐시 키를 삭제해 다음 tick이 즉시 DB를 재점검하도록 유지한다.
	 *
	 * @param nextDueEpochSec 다음 알림·미복용 마감 시각(Epoch Seconds)
	 * @param nowEpochSec 현재 기준 시각(Epoch Seconds)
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
	 * 스케줄·복약·프로필·일일 생성 변경 시 Smart Gate 캐시 키를 즉시 삭제해 다음 tick에서 DB를 재조회하도록 한다.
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
