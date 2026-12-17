package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsPillIdentificationProperties;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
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
 * 낱알 식별 검색 결과의 L1 Redis 캐시(기본 TTL 6시간, fail-open) 조회와 저장을 전담한다.
 * Redis 장애나 역직렬화 실패 시 예외를 전파하지 않고 로컬 카탈로그 DB 또는 외부 클라이언트 조회로 진행한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PillIdentificationCacheService {

	private static final String CACHE_KEY_PREFIX = "drug:identify:";
	private static final TypeReference<PageResponse<PillIdentifyItemResponse>> IDENTIFY_PAGE_TYPE =
			new TypeReference<>() {
			};

	private final StringRedisTemplate stringRedisTemplate;
	private final JsonMapper jsonMapper;
	private final MfdsPillIdentificationProperties properties;

	/**
	 * 외형 4종 조건과 페이징 파라미터를 조합한 결정적 Redis 캐시 키를 생성한다.
	 * 미입력 조건은 {@code "_"} 자리표시자로 치환해 서로 다른 조건 조합 간 키 충돌을 방지한다.
	 */
	public String buildCacheKey(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		return CACHE_KEY_PREFIX
				+ normalizePart(shape)
				+ ":" + normalizePart(color)
				+ ":" + normalizePart(printFront)
				+ ":" + normalizePart(printBack)
				+ ":" + page
				+ ":" + size;
	}

	/**
	 * Redis에서 낱알 식별 검색 캐시를 조회한다. Redis 장애 또는 역직렬화 오류 시 fail-open으로 빈 {@link Optional}을 반환한다.
	 */
	public Optional<PageResponse<PillIdentifyItemResponse>> readCache(String cacheKey) {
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
			PageResponse<PillIdentifyItemResponse> cached = jsonMapper.readValue(rawJson, IDENTIFY_PAGE_TYPE);
			return Optional.ofNullable(cached);
		} catch (RuntimeException ex) {
			log.debug("Redis 낱알 식별 캐시 조회 실패(fail-open 진행): key={}", cacheKey, ex);
			return Optional.empty();
		}
	}

	/**
	 * 낱알 식별 검색 결과를 설정된 TTL(기본 6시간)로 Redis에 저장한다. Redis 장애 시에는 fail-open으로 무시한다.
	 */
	public void writeCache(String cacheKey, PageResponse<PillIdentifyItemResponse> pageResponse) {
		if (stringRedisTemplate == null || pageResponse == null) {
			return;
		}
		try {
			ValueOperations<String, String> ops = stringRedisTemplate.opsForValue();
			if (ops == null) {
				return;
			}
			String serialized = jsonMapper.writeValueAsString(pageResponse);
			long ttlHours = properties != null ? properties.resolvedCacheTtlHours() : 6L;
			ops.set(cacheKey, serialized, Duration.ofHours(ttlHours));
		} catch (RuntimeException ex) {
			log.debug("Redis 낱알 식별 캐시 저장 실패(fail-open 무시): key={}", cacheKey, ex);
		}
	}

	private String normalizePart(String value) {
		if (value == null || value.isBlank()) {
			return "_";
		}
		return value.trim().toLowerCase(Locale.ROOT);
	}
}
