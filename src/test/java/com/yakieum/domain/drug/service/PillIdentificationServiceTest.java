package com.yakieum.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.drug.client.MfdsPillIdentificationProperties;
import com.yakieum.domain.drug.client.MockPillIdentificationClient;
import com.yakieum.domain.drug.client.PillIdentificationClient;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

/**
 * PillIdentificationService 단위 테스트 (조건 검증, 필터 조합, Redis 캐시 히트/Fail-Open, 외부 장애 502).
 */
class PillIdentificationServiceTest {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();
	private final MfdsPillIdentificationProperties properties =
			new MfdsPillIdentificationProperties(false, "https://example.test", "key", 2000, 3500, 6);

	@Test
	@DisplayName("검색 조건 4종이 모두 비어 있거나 공백이면 400 COMMON_INVALID_INPUT을 반환한다")
	void identifyPillsRejectsEmptyCriteria() {
		PillIdentificationCacheService cacheService = new PillIdentificationCacheService(null, jsonMapper, properties);
		PillIdentificationService service = new PillIdentificationService(new MockPillIdentificationClient(), cacheService);

		assertThatThrownBy(() -> service.identifyPills(null, "  ", "", null, 0, 20))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	@Test
	@DisplayName("size가 50을 초과하거나 page가 음수이면 400 COMMON_INVALID_INPUT을 반환한다")
	void identifyPillsRejectsInvalidPagination() {
		PillIdentificationCacheService cacheService = new PillIdentificationCacheService(null, jsonMapper, properties);
		PillIdentificationService service = new PillIdentificationService(new MockPillIdentificationClient(), cacheService);

		assertThatThrownBy(() -> service.identifyPills("장방형", null, null, null, 0, 51))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);

		assertThatThrownBy(() -> service.identifyPills("장방형", null, null, null, -1, 20))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.COMMON_INVALID_INPUT);
	}

	@Test
	@DisplayName("모양·색상·각인 조합 필터로 Mock 어댑터에서 일치하는 낱알을 반환한다")
	void identifyPillsFiltersByCombination() {
		PillIdentificationCacheService cacheService = new PillIdentificationCacheService(null, jsonMapper, properties);
		PillIdentificationService service = new PillIdentificationService(new MockPillIdentificationClient(), cacheService);

		PageResponse<PillIdentifyItemResponse> response =
				service.identifyPills("장방형", "하양", "tylenol", "500", 0, 20);

		assertThat(response.totalElements()).isEqualTo(1);
		assertThat(response.content()).hasSize(1);
		assertThat(response.content().getFirst().itemSeq()).isEqualTo("202106092");
	}

	@Test
	@DisplayName("Redis 캐시 히트 시 외부 클라이언트를 호출하지 않고 캐시 결과를 반환한다")
	@SuppressWarnings("unchecked")
	void identifyPillsReturnsCachedResultOnHit() {
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOps);

		PillIdentificationCacheService cacheService =
				new PillIdentificationCacheService(redisTemplate, jsonMapper, properties);
		PillIdentificationClient mockClient = mock(PillIdentificationClient.class);
		PillIdentificationService service = new PillIdentificationService(mockClient, cacheService);

		PageResponse<PillIdentifyItemResponse> cachedPage =
				new MockPillIdentificationClient().identify("장방형", "하양", "TYLENOL", null, 0, 20);
		String expectedKey = cacheService.buildCacheKey("장방형", "하양", "TYLENOL", null, 0, 20);
		when(valueOps.get(expectedKey)).thenReturn(jsonMapper.writeValueAsString(cachedPage));

		PageResponse<PillIdentifyItemResponse> result =
				service.identifyPills("장방형", "하양", "TYLENOL", null, 0, 20);

		assertThat(result.content()).hasSize(1);
		assertThat(result.content().getFirst().itemSeq()).isEqualTo("202106092");
		verify(mockClient, never()).identify(any(), any(), any(), any(), eq(0), eq(20));
	}

	@Test
	@DisplayName("Redis 장애 시 Fail-Open으로 외부 클라이언트를 호출해 정상 응답한다")
	@SuppressWarnings("unchecked")
	void identifyPillsFailsOpenOnRedisError() {
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);
		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.get(anyString())).thenThrow(new RuntimeException("Redis connection refused"));

		PillIdentificationCacheService cacheService =
				new PillIdentificationCacheService(redisTemplate, jsonMapper, properties);
		PillIdentificationService service = new PillIdentificationService(new MockPillIdentificationClient(), cacheService);

		PageResponse<PillIdentifyItemResponse> result =
				service.identifyPills("원형", "하양", "BAYER", null, 0, 10);

		assertThat(result.content()).hasSize(1);
		assertThat(result.content().getFirst().itemSeq()).isEqualTo("199900668");
		verify(valueOps).set(anyString(), anyString(), eq(Duration.ofHours(6)));
	}

	@Test
	@DisplayName("외부 식약처 클라이언트 장애 시 502 DRUG_EXTERNAL_API_ERROR를 전파한다")
	void identifyPillsPropagatesExternalApiError() {
		PillIdentificationCacheService cacheService = new PillIdentificationCacheService(null, jsonMapper, properties);
		PillIdentificationClient failingClient = mock(PillIdentificationClient.class);
		when(failingClient.identify(any(), any(), any(), any(), eq(0), eq(20)))
				.thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		PillIdentificationService service = new PillIdentificationService(failingClient, cacheService);

		assertThatThrownBy(() -> service.identifyPills("원형", null, null, null, 0, 20))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.DRUG_EXTERNAL_API_ERROR);
	}
}
