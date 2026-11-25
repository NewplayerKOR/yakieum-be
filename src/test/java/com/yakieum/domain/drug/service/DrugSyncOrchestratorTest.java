package com.yakieum.domain.drug.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.drug.client.MfdsDurClient;
import com.yakieum.domain.drug.client.MfdsDurModels.DurSafetyBundle;
import com.yakieum.domain.drug.client.MfdsDurProperties;
import com.yakieum.domain.drug.client.MfdsEasyDrugClient;
import com.yakieum.domain.drug.client.MfdsEasyDrugProperties;
import com.yakieum.domain.drug.client.MfdsPermitClient;
import com.yakieum.domain.drug.client.MfdsPermitProperties;
import com.yakieum.domain.drug.config.DrugSwrProperties;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * DrugSyncOrchestrator SWR 동시성 상한(Semaphore)·중복 방지·실행 거부 자원 해제 단위 테스트.
 */
@ExtendWith(MockitoExtension.class)
class DrugSyncOrchestratorTest {

	@Mock
	private MfdsEasyDrugClient mfdsEasyDrugClient;

	@Mock
	private MfdsPermitClient mfdsPermitClient;

	@Mock
	private MfdsDurClient mfdsDurClient;

	@Mock
	private MfdsEasyDrugProperties mfdsEasyDrugProperties;

	@Mock
	private MfdsPermitProperties mfdsPermitProperties;

	@Mock
	private MfdsDurProperties mfdsDurProperties;

	@Mock
	private DrugCachePersistenceService persistenceService;

	private ExecutorService swrExecutor;

	@AfterEach
	void tearDown() {
		if (swrExecutor != null) {
			swrExecutor.shutdownNow();
		}
	}

	@Test
	@DisplayName("SWR 동시성 상한(maxConcurrency=2)에 도달하면 3번째 품목은 외부 API를 호출하지 않고 생략되며, 슬롯 해제 후 재실행된다")
	void swrRefreshEnforcesMaxConcurrencySemaphore() throws Exception {
		swrExecutor = Executors.newVirtualThreadPerTaskExecutor();
		DrugSyncOrchestrator orchestrator = new DrugSyncOrchestrator(
				mfdsEasyDrugClient,
				mfdsPermitClient,
				mfdsDurClient,
				mfdsEasyDrugProperties,
				mfdsPermitProperties,
				mfdsDurProperties,
				persistenceService,
				swrExecutor,
				new DrugSwrProperties(2, 5L)
		);

		CountDownLatch twoStartedLatch = new CountDownLatch(2);
		CountDownLatch releaseFirstTwoLatch = new CountDownLatch(1);
		CountDownLatch thirdDoneLatch = new CountDownLatch(1);
		DurSafetyBundle emptyBundle = new DurSafetyBundle(
				List.of(), List.of(), List.of(), List.of(),
				List.of(), List.of(), List.of(), List.of()
		);

		when(mfdsDurClient.fetchSafetyBundleByItemSeq("SEQ_1")).thenAnswer(inv -> {
			twoStartedLatch.countDown();
			releaseFirstTwoLatch.await(3, TimeUnit.SECONDS);
			return emptyBundle;
		});
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("SEQ_2")).thenAnswer(inv -> {
			twoStartedLatch.countDown();
			releaseFirstTwoLatch.await(3, TimeUnit.SECONDS);
			return emptyBundle;
		});
		when(mfdsDurClient.fetchSafetyBundleByItemSeq("SEQ_3")).thenAnswer(inv -> {
			thirdDoneLatch.countDown();
			return emptyBundle;
		});

		orchestrator.triggerBackgroundSwrRefresh("SEQ_1", false, true);
		orchestrator.triggerBackgroundSwrRefresh("SEQ_2", false, true);
		assertThat(twoStartedLatch.await(2, TimeUnit.SECONDS)).isTrue();
		assertThat(orchestrator.availableSwrPermits()).isZero();
		assertThat(orchestrator.isSwrInFlight("SEQ_1")).isTrue();
		assertThat(orchestrator.isSwrInFlight("SEQ_2")).isTrue();

		// 3번째 품목은 Semaphore 슬롯 소진으로 fail-fast 생략
		orchestrator.triggerBackgroundSwrRefresh("SEQ_3", false, true);
		assertThat(orchestrator.isSwrInFlight("SEQ_3")).isFalse();
		verify(mfdsDurClient, never()).fetchSafetyBundleByItemSeq("SEQ_3");

		// 앞선 2건 완료 대기 후 세마포어 원복 검증
		releaseFirstTwoLatch.countDown();
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
		while (orchestrator.availableSwrPermits() < 2 && System.nanoTime() < deadline) {
			Thread.sleep(10);
		}
		assertThat(orchestrator.availableSwrPermits()).isEqualTo(2);
		assertThat(orchestrator.isSwrInFlight("SEQ_1")).isFalse();
		assertThat(orchestrator.isSwrInFlight("SEQ_2")).isFalse();
		verify(persistenceService, times(2)).persistSwrRefreshResult(
				any(), eq(false), eq(true), eq(Optional.empty()), eq(Optional.empty()), any(), eq(null)
		);

		// 슬롯 복구 후 3번째 품목 재트리거 시 정상 실행
		orchestrator.triggerBackgroundSwrRefresh("SEQ_3", false, true);
		assertThat(thirdDoneLatch.await(2, TimeUnit.SECONDS)).isTrue();
		verify(mfdsDurClient, times(1)).fetchSafetyBundleByItemSeq("SEQ_3");
		verify(persistenceService, org.mockito.Mockito.timeout(2000).times(3)).persistSwrRefreshResult(
				any(), eq(false), eq(true), eq(Optional.empty()), eq(Optional.empty()), any(), eq(null)
		);
	}

	@Test
	@DisplayName("Executor가 작업을 거부(RejectedExecutionException)하면 Semaphore와 In-Flight 상태를 즉시 원복한다")
	void rejectedExecutionReleasesSemaphoreAndInFlightKey() {
		ExecutorService rejectedExecutor = mock(ExecutorService.class);
		doThrow(new RejectedExecutionException("shutting down"))
				.when(rejectedExecutor).execute(any(Runnable.class));

		DrugSyncOrchestrator orchestrator = new DrugSyncOrchestrator(
				mfdsEasyDrugClient,
				mfdsPermitClient,
				mfdsDurClient,
				mfdsEasyDrugProperties,
				mfdsPermitProperties,
				mfdsDurProperties,
				persistenceService,
				rejectedExecutor,
				new DrugSwrProperties(2, 5L)
		);

		orchestrator.triggerBackgroundSwrRefresh("SEQ_REJECTED", true, true);

		assertThat(orchestrator.isSwrInFlight("SEQ_REJECTED")).isFalse();
		assertThat(orchestrator.availableSwrPermits()).isEqualTo(2);
		verify(persistenceService, never()).persistSwrRefreshResult(
				any(), anyBoolean(), anyBoolean(), any(), any(), any(), any()
		);
	}
}
