package com.phillog.domain.drug.service;

import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.global.common.PageResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 의약품 통합 검색 결과 Redis 캐시(TTL 6시간, fail-open) 조회·저장 전담 서비스.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DrugSearchCacheService {

	private static final long SEARCH_CACHE_TTL_HOURS = 6L;
	private static final String SEARCH_CACHE_KEY_PREFIX = "drug:search:";
	private static final TypeReference<PageResponse<DrugSearchItemResponse>> SEARCH_PAGE_TYPE =
			new TypeReference<>() {
			};

	private final StringRedisTemplate stringRedisTemplate;
	private final JsonMapper jsonMapper;

	/**
	 * 검색 조건을 정규화한 Redis 캐시 키를 생성한다.
	 */
	public String buildSearchCacheKey(
			String keyword,
			String etcOtc,
			boolean includeCanceled,
			int page,
			int size
	) {
		return SEARCH_CACHE_KEY_PREFIX
				+ keyword.toLowerCase(Locale.ROOT)
				+ ":" + etcOtc
				+ ":" + includeCanceled
				+ ":" + page
				+ ":" + size;
	}

	/**
	 * Redis 검색 캐시를 조회한다. Redis 장애 또는 역직렬화 오류 시 fail-open으로 빈 Optional을 반환한다.
	 */
	public Optional<PageResponse<DrugSearchItemResponse>> readSearchCache(String cacheKey) {
		if (stringRedisTemplate == null) {
			return Optional.empty();
		}
		try {
			ValueOperations<String, String> ops = stringRedisTemplate.opsForValue();
			if (ops == null) {
				return Optional.empty();
			}
			String rawJson = ops.get(cacheKey);
			if (rawJson == null || rawJson.isBlank()) {
				return Optional.empty();
			}
			PageResponse<DrugSearchItemResponse> cached = jsonMapper.readValue(rawJson, SEARCH_PAGE_TYPE);
			return Optional.ofNullable(cached);
		} catch (RuntimeException ex) {
			log.debug("Redis 의약품 검색 캐시 조회 실패(fail-open 진행): key={}", cacheKey, ex);
			return Optional.empty();
		}
	}

	/**
	 * 의약품 검색 결과를 Redis에 6시간 TTL로 저장한다. 장애 시 fail-open으로 무시한다.
	 */
	public void writeSearchCache(String cacheKey, PageResponse<DrugSearchItemResponse> pageResponse) {
		if (stringRedisTemplate == null || pageResponse == null) {
			return;
		}
		try {
			ValueOperations<String, String> ops = stringRedisTemplate.opsForValue();
			if (ops == null) {
				return;
			}
			String serialized = jsonMapper.writeValueAsString(pageResponse);
			ops.set(cacheKey, serialized, Duration.ofHours(SEARCH_CACHE_TTL_HOURS));
		} catch (RuntimeException ex) {
			log.debug("Redis 의약품 검색 캐시 저장 실패(fail-open 무시): key={}", cacheKey, ex);
		}
	}
}
