package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsPillIdentificationClient;
import com.yakieum.domain.drug.client.MfdsPillIdentificationProperties;
import com.yakieum.domain.drug.client.MfdsResponseSupport.MfdsPageResult;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.domain.drug.repository.PillIdentificationBatchRepository;
import com.yakieum.domain.drug.repository.PillIdentificationItemRepository;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 식약처 낱알식별 마스터(MdcinGrnIdntfcInfoService03) 전체 카탈로그를 Virtual Threads로 병렬 수집해
 * 로컬 DB에 동기화하는 서비스이다.
 *
 * <p>JVM 내 {@link AtomicBoolean} 락과 Redis 분산 락({@code SET NX}, TTL 30분)으로 다중 인스턴스 환경의
 * 중복 전체 동기화를 차단한다. 1페이지 선행 조회로 전체 규모를 파악한 뒤 2~N페이지를 {@link Semaphore} 동시성
 * 상한 내에서 병렬 수집하고, 페이지 단위로 JDBC Batch Upsert를 수행해 기동 시 초기 적재와 일 1회 정기 갱신을 처리한다.
 */
@Slf4j
@Service
public class PillIdentificationSyncService {

	public static final String SYNC_LOCK_KEY = "lock:pill-identification:catalog-sync";
	private static final Duration SYNC_LOCK_TTL = Duration.ofMinutes(30);
	private static final int MAX_PAGE_FETCH_ATTEMPTS = 2;
	private static final long RETRY_BACKOFF_MILLIS = 150L;
	// TTL 만료 뒤 다른 인스턴스가 획득한 분산 락을 오삭제하지 않도록 토큰 일치 시에만 원자적으로 삭제한다.
	private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
			"if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
			Long.class
	);

	private final ObjectProvider<MfdsPillIdentificationClient> mfdsClientProvider;
	private final MfdsPillIdentificationClient directMfdsClient;
	private final PillIdentificationBatchRepository batchRepository;
	private final PillIdentificationItemRepository itemRepository;
	private final MfdsPillIdentificationProperties properties;
	private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
	private final StringRedisTemplate directRedisTemplate;
	private final AtomicBoolean syncing = new AtomicBoolean(false);

	/**
	 * 운영·통합 환경용 주 생성자이다.
	 * 실연동 비활성화나 Redis 미구성 환경에서도 안전하게 기동되도록 선택 의존성을 {@link ObjectProvider}로 지연 조회한다.
	 */
	@Autowired
	public PillIdentificationSyncService(
			ObjectProvider<MfdsPillIdentificationClient> mfdsClientProvider,
			PillIdentificationBatchRepository batchRepository,
			PillIdentificationItemRepository itemRepository,
			MfdsPillIdentificationProperties properties,
			ObjectProvider<StringRedisTemplate> redisTemplateProvider
	) {
		this.mfdsClientProvider = mfdsClientProvider;
		this.directMfdsClient = null;
		this.batchRepository = batchRepository;
		this.itemRepository = itemRepository;
		this.properties = properties;
		this.redisTemplateProvider = redisTemplateProvider;
		this.directRedisTemplate = null;
	}

	/**
	 * Mock 클라이언트와 Redis 템플릿을 직접 주입하는 단위 테스트용 생성자이다.
	 */
	public PillIdentificationSyncService(
			MfdsPillIdentificationClient mfdsClient,
			PillIdentificationBatchRepository batchRepository,
			PillIdentificationItemRepository itemRepository,
			MfdsPillIdentificationProperties properties,
			StringRedisTemplate redisTemplate
	) {
		this.mfdsClientProvider = null;
		this.directMfdsClient = mfdsClient;
		this.batchRepository = batchRepository;
		this.itemRepository = itemRepository;
		this.properties = properties;
		this.redisTemplateProvider = null;
		this.directRedisTemplate = redisTemplate;
	}

	/**
	 * 애플리케이션 기동 완료 후 실연동 모드의 로컬 카탈로그가 비어 있으면 비동기로 초기 적재를 수행한다.
	 */
	@EventListener(ApplicationReadyEvent.class)
	public void onApplicationReady() {
		if (!isSyncActive() || !properties.isSyncOnStartup()) {
			return;
		}
		triggerAsyncSyncIfEmpty();
	}

	/**
	 * 매일 정기 스케줄(기본 04:00 KST)로 식약처 낱알 마스터 전체를 갱신한다.
	 */
	@Scheduled(cron = "${mfds.pill-identification.sync-cron:0 0 4 * * *}", zone = "Asia/Seoul")
	public void runScheduledCatalogSync() {
		if (!isSyncActive()) {
			return;
		}
		syncFullCatalog();
	}

	/**
	 * 로컬 카탈로그가 비어 있고 동기화가 실행 중이 아니면 별도 Virtual Thread로 비동기 초기 적재를 시작한다.
	 * {@code SELECT COUNT(*)} 대신 {@link PillIdentificationItemRepository#existsAnyItem()}으로 적재 여부를 가볍게 판별한다.
	 */
	public boolean triggerAsyncSyncIfEmpty() {
		if (!isSyncActive() || syncing.get()) {
			return false;
		}
		if (itemRepository.existsAnyItem()) {
			return false;
		}
		Thread.ofVirtual()
				.name("pill-catalog-sync-", 0)
				.start(this::syncFullCatalog);
		return true;
	}

	/**
	 * 식약처 낱알식별 마스터 전체 페이지를 Virtual Threads로 병렬 수집해 로컬 DB에 배치 Upsert한다.
	 *
	 * <p>1페이지 조회 실패 시에는 전체 페이지 수를 산출할 수 없으므로 즉시 중단하지만, 2~N페이지의 개별 실패는
	 * {@code failedPages}에만 집계하고 나머지 페이지 적재를 계속 진행한다.
	 */
	public SyncResult syncFullCatalog() {
		// 1. 동기화 활성화 여부 확인 후 JVM 로컬 락과 Redis 분산 락을 순차 획득해 중복 실행을 방지한다.
		MfdsPillIdentificationClient client = resolveMfdsClient();
		if (properties == null || !properties.isEnabled() || client == null) {
			return SyncResult.skipped("disabled");
		}
		if (!syncing.compareAndSet(false, true)) {
			return SyncResult.skipped("already-running");
		}

		LockHandle lockHandle = acquireDistributedLock();
		if (!lockHandle.acquired()) {
			syncing.set(false);
			return SyncResult.skipped("lock-held");
		}

		long startNanos = System.nanoTime();
		try {
			int pageSize = properties.resolvedSyncPageSize();
			int concurrency = properties.resolvedSyncConcurrency();
			OffsetDateTime syncedAt = OffsetDateTime.now();

			// 2. 1페이지를 선행 조회해 전체 건수·총 페이지 수를 확정하고 1페이지 항목을 즉시 배치 Upsert한다.
			MfdsPageResult<PillIdentifyItemResponse> firstPage;
			try {
				firstPage = fetchPageWithRetry(client, 1, pageSize);
			} catch (RuntimeException ex) {
				log.warn("식약처 낱알 마스터 1페이지 조회 실패로 동기화를 중단합니다.", ex);
				return new SyncResult(0, 0, 0, 1, 0, "first-page-failed");
			}

			int totalCount = Math.max(firstPage.totalCount(), firstPage.items().size());
			int totalPages = totalCount == 0 ? 0 : (int) Math.ceil((double) totalCount / pageSize);
			AtomicInteger succeededPages = new AtomicInteger(totalPages > 0 ? 1 : 0);
			AtomicInteger failedPages = new AtomicInteger(0);
			AtomicInteger upsertedCount = new AtomicInteger(
					batchRepository.upsertBatch(firstPage.items(), syncedAt)
			);

			// 3. 2~N페이지를 Virtual Threads로 병렬 수집하되 Semaphore로 외부 API 동시 호출 수만 제한한다.
			if (totalPages > 1) {
				Semaphore semaphore = new Semaphore(concurrency);
				try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
					List<CompletableFuture<Void>> futures = new ArrayList<>(totalPages - 1);
					for (int pageNo = 2; pageNo <= totalPages; pageNo++) {
						final int targetPage = pageNo;
						futures.add(CompletableFuture.runAsync(() -> {
							MfdsPageResult<PillIdentifyItemResponse> pageResult = null;
							boolean acquired = false;
							try {
								semaphore.acquire();
								acquired = true;
								pageResult = fetchPageWithRetry(client, targetPage, pageSize);
							} catch (InterruptedException ex) {
								Thread.currentThread().interrupt();
								failedPages.incrementAndGet();
								return;
							} catch (RuntimeException ex) {
								failedPages.incrementAndGet();
								log.warn("식약처 낱알 마스터 페이지 동기화 실패(계속 진행): pageNo={}", targetPage, ex);
								return;
							} finally {
								// 외부 HTTP 수집 직후 퍼밋을 즉시 반환해 DB Upsert 구간이 외부 동시성 슬롯을 점유하지 않게 분리한다.
								if (acquired) {
									semaphore.release();
								}
							}

							try {
								int saved = batchRepository.upsertBatch(pageResult.items(), syncedAt);
								upsertedCount.addAndGet(saved);
								succeededPages.incrementAndGet();
							} catch (RuntimeException ex) {
								failedPages.incrementAndGet();
								log.warn("식약처 낱알 마스터 배치 Upsert 실패: pageNo={}", targetPage, ex);
							}
						}, executor));
					}
					CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
				}
			}

			long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
			log.info(
					"식약처 낱알 마스터 동기화 완료: totalCount={}, totalPages={}, succeededPages={}, "
							+ "failedPages={}, upsertedCount={}, elapsedMs={}",
					totalCount,
					totalPages,
					succeededPages.get(),
					failedPages.get(),
					upsertedCount.get(),
					elapsedMs
			);
			return new SyncResult(
					totalCount,
					totalPages,
					succeededPages.get(),
					failedPages.get(),
					upsertedCount.get(),
					null
			);
		} finally {
			releaseDistributedLock(lockHandle);
			syncing.set(false);
		}
	}

	public boolean isSyncing() {
		return syncing.get();
	}

	/**
	 * 일시적인 식약처 네트워크 오류를 흡수하기 위해 페이지당 최대 2회(150ms 백오프) 조회를 재시도한다.
	 */
	private MfdsPageResult<PillIdentifyItemResponse> fetchPageWithRetry(
			MfdsPillIdentificationClient client,
			int pageNo,
			int pageSize
	) {
		RuntimeException lastException = null;
		for (int attempt = 1; attempt <= MAX_PAGE_FETCH_ATTEMPTS; attempt++) {
			try {
				MfdsPageResult<PillIdentifyItemResponse> result = client.fetchPage(pageNo, pageSize);
				return result != null ? result : MfdsPageResult.empty();
			} catch (RuntimeException ex) {
				lastException = ex;
				if (attempt < MAX_PAGE_FETCH_ATTEMPTS) {
					sleepQuietly(RETRY_BACKOFF_MILLIS);
				}
			}
		}
		throw lastException;
	}

	/**
	 * 다중 인스턴스 중복 동기화를 막기 위해 Redis {@code SET NX} 기반 분산 락(TTL 30분)을 획득한다.
	 * Redis가 미구성 상태이거나 일시 장애가 발생하면 초기 적재가 영구 차단되지 않도록 fail-open으로 진행한다.
	 */
	private LockHandle acquireDistributedLock() {
		StringRedisTemplate redisTemplate = resolveRedisTemplate();
		if (redisTemplate == null) {
			return LockHandle.failOpen();
		}
		String lockToken = UUID.randomUUID().toString();
		try {
			ValueOperations<String, String> ops = redisTemplate.opsForValue();
			if (ops == null) {
				return LockHandle.failOpen();
			}
			boolean acquired = Boolean.TRUE.equals(ops.setIfAbsent(SYNC_LOCK_KEY, lockToken, SYNC_LOCK_TTL));
			return acquired ? LockHandle.held(lockToken) : LockHandle.denied();
		} catch (RuntimeException ex) {
			log.warn("낱알 마스터 동기화 Redis 분산 락 획득 실패(fail-open 진행): key={}", SYNC_LOCK_KEY, ex);
			return LockHandle.failOpen();
		}
	}

	private void releaseDistributedLock(LockHandle lockHandle) {
		if (!lockHandle.redisLocked() || lockHandle.token() == null) {
			return;
		}
		StringRedisTemplate redisTemplate = resolveRedisTemplate();
		if (redisTemplate == null) {
			return;
		}
		try {
			redisTemplate.execute(UNLOCK_SCRIPT, List.of(SYNC_LOCK_KEY), lockHandle.token());
		} catch (RuntimeException ex) {
			log.warn("낱알 마스터 동기화 Redis 분산 락 해제 실패(무시): key={}", SYNC_LOCK_KEY, ex);
		}
	}

	private boolean isSyncActive() {
		return properties != null
				&& properties.isEnabled()
				&& properties.isSyncEnabled()
				&& resolveMfdsClient() != null;
	}

	private MfdsPillIdentificationClient resolveMfdsClient() {
		if (directMfdsClient != null) {
			return directMfdsClient;
		}
		return mfdsClientProvider != null ? mfdsClientProvider.getIfAvailable() : null;
	}

	private StringRedisTemplate resolveRedisTemplate() {
		if (directRedisTemplate != null) {
			return directRedisTemplate;
		}
		return redisTemplateProvider != null ? redisTemplateProvider.getIfAvailable() : null;
	}

	private static void sleepQuietly(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private record LockHandle(boolean acquired, boolean redisLocked, String token) {
		private static LockHandle held(String token) {
			return new LockHandle(true, true, token);
		}

		private static LockHandle failOpen() {
			return new LockHandle(true, false, null);
		}

		private static LockHandle denied() {
			return new LockHandle(false, false, null);
		}
	}

	/**
	 * 낱알 마스터 동기화 실행 요약 결과이다.
	 */
	public record SyncResult(
			int totalCount,
			int totalPages,
			int succeededPages,
			int failedPages,
			int upsertedCount,
			String skippedReason
	) {

		public static SyncResult skipped(String reason) {
			return new SyncResult(0, 0, 0, 0, 0, reason);
		}

		public boolean isSkipped() {
			return skippedReason != null;
		}
	}
}
