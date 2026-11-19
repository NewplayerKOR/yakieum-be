package com.phillog.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.phillog.domain.drug.dto.DrugSearchItemResponse;
import com.phillog.domain.drug.entity.DrugDataSource;
import com.phillog.global.common.PageResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

/**
 * DrugSearchCacheService 공용 JsonMapper 주입 및 Redis fail-open 동작 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class DrugSearchCacheServiceTest {

	@Mock
	private StringRedisTemplate stringRedisTemplate;

	@Mock
	private ValueOperations<String, String> valueOperations;

	private final JsonMapper sharedJsonMapper = JsonMapper.builder().build();

	private DrugSearchCacheService drugSearchCacheService;

	@BeforeEach
	void setUp() {
		drugSearchCacheService = new DrugSearchCacheService(stringRedisTemplate, sharedJsonMapper);
	}

	@Test
	@DisplayName("검색 캐시 키는 키워드를 소문자로 정규화하고 필터·페이지 조건을 포함한다")
	void buildSearchCacheKeyNormalizesKeyword() {
		String key = drugSearchCacheService.buildSearchCacheKey("Tylenol", "OTC", false, 0, 10);

		assertThat(key).isEqualTo("drug:search:tylenol:OTC:false:0:10");
	}

	@Test
	@DisplayName("주입된 공용 JsonMapper로 검색 결과를 직렬화 저장(TTL 6h)하고 역직렬화 조회한다")
	void writeAndReadSearchCacheWithSharedJsonMapper() {
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);

		DrugSearchItemResponse item = new DrugSearchItemResponse(
				10L,
				"202106092",
				"타이레놀정500밀리그람",
				"(주)한국얀센",
				"일반의약품",
				"아세트아미노펜",
				"흰색의 장방형 필름코팅정제",
				"해열 및 진통",
				"https://nedrug.mfds.go.kr/img/202106092",
				DrugDataSource.HYBRID
		);
		PageResponse<DrugSearchItemResponse> page = PageResponse.from(
				new PageImpl<>(List.of(item), PageRequest.of(0, 10), 1)
		);
		String key = drugSearchCacheService.buildSearchCacheKey("타이레놀", "ALL", false, 0, 10);
		String expectedJson = sharedJsonMapper.writeValueAsString(page);

		drugSearchCacheService.writeSearchCache(key, page);
		verify(valueOperations).set(eq(key), eq(expectedJson), eq(Duration.ofHours(6)));

		when(valueOperations.get(key)).thenReturn(expectedJson);
		Optional<PageResponse<DrugSearchItemResponse>> read = drugSearchCacheService.readSearchCache(key);

		assertThat(read).isPresent();
		assertThat(read.get().content()).hasSize(1);
		assertThat(read.get().content().getFirst().itemSeq()).isEqualTo("202106092");
	}

	@Test
	@DisplayName("Redis 장애 또는 손상된 JSON 발생 시 예외를 전파하지 않고 fail-open으로 처리한다")
	void readAndWriteFailOpenOnRedisError() {
		when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
		when(valueOperations.get("drug:search:err:ALL:false:0:10"))
				.thenThrow(new RedisConnectionFailureException("Redis down"));
		when(valueOperations.get("drug:search:bad-json:ALL:false:0:10"))
				.thenReturn("{invalid-json");
		doThrow(new RedisConnectionFailureException("Redis down"))
				.when(valueOperations).set(anyString(), anyString(), any(Duration.class));

		assertThat(drugSearchCacheService.readSearchCache("drug:search:err:ALL:false:0:10")).isEmpty();
		assertThat(drugSearchCacheService.readSearchCache("drug:search:bad-json:ALL:false:0:10")).isEmpty();

		PageResponse<DrugSearchItemResponse> emptyPage = PageResponse.from(
				new PageImpl<>(List.of(), PageRequest.of(0, 10), 0)
		);
		drugSearchCacheService.writeSearchCache("drug:search:err:ALL:false:0:10", emptyPage);
	}
}
