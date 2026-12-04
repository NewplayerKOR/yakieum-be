package com.yakieum.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.drug.client.MfdsPillIdentificationClient;
import com.yakieum.domain.drug.client.MfdsPillIdentificationProperties;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.domain.drug.repository.PillIdentificationBatchRepository;
import com.yakieum.domain.drug.repository.PillIdentificationItemRepository;
import com.yakieum.domain.drug.service.PillIdentificationSyncService.SyncResult;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * PillIdentificationSyncService 단위 테스트 (병렬 수집, 분산 락 경합, Fail-Open, 부분 실패 내성).
 */
class PillIdentificationSyncServiceTest {

	private final MfdsPillIdentificationProperties enabledProperties = new MfdsPillIdentificationProperties(
			true,
			"https://apis.data.go.kr/1471000/MdcinGrnIdntfcInfoService03",
			"test-key",
			2000,
			3500,
			6,
			true,
			false,
			"0 0 4 * * *",
			2,
			4,
			10_000
	);

	@Test
	@DisplayName("다중 페이지를 Virtual Threads 병렬 수집하여 배치 Upsert하고 Redis 분산 락을 해제한다")
	@SuppressWarnings("unchecked")
	void syncFullCatalogFetchesMultiplePagesInParallel() {
		MfdsPillIdentificationClient client = mock(MfdsPillIdentificationClient.class);
		PillIdentificationBatchRepository batchRepo = mock(PillIdentificationBatchRepository.class);
		PillIdentificationItemRepository itemRepo = mock(PillIdentificationItemRepository.class);
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);

		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.setIfAbsent(eq(PillIdentificationSyncService.SYNC_LOCK_KEY), anyString(), any(Duration.class)))
				.thenReturn(true);

		when(client.fetchPage(1, 2)).thenReturn(new MfdsPageResult<>(5, List.of(sample("1"), sample("2"))));
		when(client.fetchPage(2, 2)).thenReturn(new MfdsPageResult<>(5, List.of(sample("3"), sample("4"))));
		when(client.fetchPage(3, 2)).thenReturn(new MfdsPageResult<>(5, List.of(sample("5"))));
		when(batchRepo.upsertBatch(anyList(), any())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());

		PillIdentificationSyncService syncService = new PillIdentificationSyncService(
				client,
				batchRepo,
				itemRepo,
				enabledProperties,
				redisTemplate
		);

		SyncResult result = syncService.syncFullCatalog();

		assertThat(result.isSkipped()).isFalse();
		assertThat(result.totalCount()).isEqualTo(5);
		assertThat(result.totalPages()).isEqualTo(3);
		assertThat(result.succeededPages()).isEqualTo(3);
		assertThat(result.failedPages()).isZero();
		assertThat(result.upsertedCount()).isEqualTo(5);
		verify(redisTemplate).execute(any(), eq(List.of(PillIdentificationSyncService.SYNC_LOCK_KEY)), any());
	}

	@Test
	@DisplayName("다른 인스턴스가 Redis 분산 락을 보유 중이면 동기화를 건너뛴다")
	@SuppressWarnings("unchecked")
	void syncFullCatalogSkipsWhenLockHeld() {
		MfdsPillIdentificationClient client = mock(MfdsPillIdentificationClient.class);
		PillIdentificationBatchRepository batchRepo = mock(PillIdentificationBatchRepository.class);
		PillIdentificationItemRepository itemRepo = mock(PillIdentificationItemRepository.class);
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);

		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.setIfAbsent(eq(PillIdentificationSyncService.SYNC_LOCK_KEY), anyString(), any(Duration.class)))
				.thenReturn(false);

		PillIdentificationSyncService syncService = new PillIdentificationSyncService(
				client,
				batchRepo,
				itemRepo,
				enabledProperties,
				redisTemplate
		);

		SyncResult result = syncService.syncFullCatalog();

		assertThat(result.isSkipped()).isTrue();
		assertThat(result.skippedReason()).isEqualTo("lock-held");
		verify(client, never()).fetchPage(anyInt(), anyInt());
	}

	@Test
	@DisplayName("Redis 락 획득 중 장애가 발생해도 Fail-Open으로 동기화를 정상 수행한다")
	@SuppressWarnings("unchecked")
	void syncFullCatalogFailsOpenOnRedisError() {
		MfdsPillIdentificationClient client = mock(MfdsPillIdentificationClient.class);
		PillIdentificationBatchRepository batchRepo = mock(PillIdentificationBatchRepository.class);
		PillIdentificationItemRepository itemRepo = mock(PillIdentificationItemRepository.class);
		StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
		ValueOperations<String, String> valueOps = mock(ValueOperations.class);

		when(redisTemplate.opsForValue()).thenReturn(valueOps);
		when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class)))
				.thenThrow(new RuntimeException("Redis down"));
		when(client.fetchPage(1, 2)).thenReturn(new MfdsPageResult<>(2, List.of(sample("1"), sample("2"))));
		when(batchRepo.upsertBatch(anyList(), any())).thenReturn(2);

		PillIdentificationSyncService syncService = new PillIdentificationSyncService(
				client,
				batchRepo,
				itemRepo,
				enabledProperties,
				redisTemplate
		);

		SyncResult result = syncService.syncFullCatalog();

		assertThat(result.isSkipped()).isFalse();
		assertThat(result.succeededPages()).isEqualTo(1);
		assertThat(result.upsertedCount()).isEqualTo(2);
	}

	@Test
	@DisplayName("일부 페이지 조회가 재시도 후에도 실패해도 나머지 페이지는 정상 적재한다")
	void syncFullCatalogContinuesWhenSinglePageFails() {
		MfdsPillIdentificationClient client = mock(MfdsPillIdentificationClient.class);
		PillIdentificationBatchRepository batchRepo = mock(PillIdentificationBatchRepository.class);
		PillIdentificationItemRepository itemRepo = mock(PillIdentificationItemRepository.class);

		when(client.fetchPage(1, 2)).thenReturn(new MfdsPageResult<>(6, List.of(sample("1"), sample("2"))));
		when(client.fetchPage(2, 2)).thenThrow(new BusinessException(ErrorCode.DRUG_EXTERNAL_API_ERROR));
		when(client.fetchPage(3, 2)).thenReturn(new MfdsPageResult<>(6, List.of(sample("5"), sample("6"))));
		when(batchRepo.upsertBatch(anyList(), any())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());

		PillIdentificationSyncService syncService = new PillIdentificationSyncService(
				client,
				batchRepo,
				itemRepo,
				enabledProperties,
				null
		);

		SyncResult result = syncService.syncFullCatalog();

		assertThat(result.totalPages()).isEqualTo(3);
		assertThat(result.succeededPages()).isEqualTo(2);
		assertThat(result.failedPages()).isEqualTo(1);
		assertThat(result.upsertedCount()).isEqualTo(4);
	}

	@Test
	@DisplayName("triggerAsyncSyncIfEmpty는 count() 대신 existsAnyItem()을 사용해 이미 적재된 카탈로그의 동기화를 건너뛴다")
	void triggerAsyncSyncIfEmptySkipsUsingExistsAnyItemWhenPopulated() {
		MfdsPillIdentificationClient client = mock(MfdsPillIdentificationClient.class);
		PillIdentificationBatchRepository batchRepo = mock(PillIdentificationBatchRepository.class);
		PillIdentificationItemRepository itemRepo = mock(PillIdentificationItemRepository.class);
		when(itemRepo.existsAnyItem()).thenReturn(true);

		PillIdentificationSyncService syncService = new PillIdentificationSyncService(
				client,
				batchRepo,
				itemRepo,
				enabledProperties,
				null
		);

		assertThat(syncService.triggerAsyncSyncIfEmpty()).isFalse();
		verify(itemRepo).existsAnyItem();
		verify(itemRepo, never()).count();
		verify(client, never()).fetchPage(anyInt(), anyInt());
	}

	private static PillIdentifyItemResponse sample(String seq) {
		return new PillIdentifyItemResponse(
				seq,
				"테스트약-" + seq,
				"테스트제약",
				"원형",
				"하양",
				null,
				"TEST",
				null,
				"백색 원형 정제",
				"해열제",
				null
		);
	}
}
