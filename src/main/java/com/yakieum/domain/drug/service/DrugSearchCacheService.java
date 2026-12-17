package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.dto.DrugSearchItemResponse;
import com.yakieum.global.common.PageResponse;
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
 * 의약품 통합 검색 결과의 L1 Redis 캐시(TTL 6시간, fail-open) 조회와 저장을 전담한다.
 * Redis 연결 오류나 역직렬화 장애가 발생해도 예외를 전파하지 않고 하위 조회 계층으로 진행하도록 보장한다.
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
	 * 검색어(소문자 정규화)와 필터·페이징 조건을 조합한 결정적 Redis 캐시 키를 생성한다.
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
	 * Redis에서 의약품 검색 결과 캐시를 조회한다.
	 * Redis 미구성 환경이나 장애·역직렬화 오류 시 fail-open 정책에 따라 빈 {@link Optional}을 반환한다.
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
	 * 의약품 검색 결과를 Redis에 6시간 TTL로 저장한다. Redis 장애 시에는 fail-open으로 오류를 무시한다.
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
