package com.yakieum.domain.drug.service;

import com.yakieum.domain.drug.client.MfdsPillIdentificationProperties;
import com.yakieum.domain.drug.client.PillIdentificationClient;
import com.yakieum.domain.drug.dto.PillIdentifyItemResponse;
import com.yakieum.domain.drug.entity.PillIdentificationItem;
import com.yakieum.domain.drug.repository.PillIdentificationItemRepository;
import com.yakieum.global.common.PageResponse;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

/**
 * 식약처 낱알식별 검색 비즈니스 로직과 L1 Redis 6시간 Fail-Open 캐싱을 담당하는 서비스이다
 * (SRS.md 5.14절, API_SPEC.md 14.1절).
 *
 * <p>실연동 모드({@code MFDS_PILL_ID_ENABLED=true})에서는 로컬 카탈로그 DB({@code pill_identification_items})에서
 * 외형 4종 조건을 SQL로 정확히 필터링·페이징한다. 로컬 조회 결과가 0건일 때만 {@code existsAnyItem()}
 * ({@code SELECT 1 LIMIT 1})으로 "실제 일치 항목 없음"과 "초기 미적재 빈 카탈로그"를 분기하며,
 * Mock/비활성 모드에서는 {@link PillIdentificationClient}를 직접 호출한다.
 */
@Service
public class PillIdentificationService {

	private static final int MAX_PAGE_SIZE = 50;
	private static final char LIKE_ESCAPE_CHAR = '\\';

	private final PillIdentificationClient pillIdentificationClient;
	private final PillIdentificationCacheService cacheService;
	private final MfdsPillIdentificationProperties properties;
	private final PillIdentificationItemRepository itemRepository;
	private final PillIdentificationSyncService syncService;

	/**
	 * 로컬 카탈로그 의존성이 없는 기존 단위 테스트 호환용 2인자 생성자이다.
	 */
	public PillIdentificationService(
			PillIdentificationClient pillIdentificationClient,
			PillIdentificationCacheService cacheService
	) {
		this(pillIdentificationClient, cacheService, null, null, null);
	}

	@Autowired
	public PillIdentificationService(
			PillIdentificationClient pillIdentificationClient,
			PillIdentificationCacheService cacheService,
			MfdsPillIdentificationProperties properties,
			PillIdentificationItemRepository itemRepository,
			PillIdentificationSyncService syncService
	) {
		this.pillIdentificationClient = pillIdentificationClient;
		this.cacheService = cacheService;
		this.properties = properties;
		this.itemRepository = itemRepository;
		this.syncService = syncService;
	}

	/**
	 * 모양·색상·앞면 각인·뒷면 각인 조건 중 최소 1개 이상을 받아 낱알 후보 목록을 조회한다.
	 */
	public PageResponse<PillIdentifyItemResponse> identifyPills(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		// 1. 외형 조건 4종을 정규화하고 최소 1개 입력 여부 및 페이징 범위를 검증한다.
		String normalizedShape = normalizeNullable(shape);
		String normalizedColor = normalizeNullable(color);
		String normalizedPrintFront = normalizeNullable(printFront);
		String normalizedPrintBack = normalizeNullable(printBack);

		if (normalizedShape == null
				&& normalizedColor == null
				&& normalizedPrintFront == null
				&& normalizedPrintBack == null) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"모양, 색상, 앞면 각인, 뒷면 각인 중 최소 1개 이상의 검색 조건을 입력해야 합니다."
			);
		}
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new BusinessException(
					ErrorCode.COMMON_INVALID_INPUT,
					"page는 0 이상, size는 1 이상 50 이하여야 합니다."
			);
		}

		// 2. L1 Redis 캐시를 먼저 조회해 히트 시 DB·외부 API 호출 없이 즉시 반환한다.
		String cacheKey = cacheService.buildCacheKey(
				normalizedShape,
				normalizedColor,
				normalizedPrintFront,
				normalizedPrintBack,
				page,
				size
		);
		Optional<PageResponse<PillIdentifyItemResponse>> cached = cacheService.readCache(cacheKey);
		if (cached.isPresent()) {
			return cached.get();
		}

		// 3. 실연동 모드에서는 로컬 마스터 카탈로그를 우선 검색한다.
		if (isLocalCatalogMode()) {
			PageResponse<PillIdentifyItemResponse> localResult = searchLocalCatalog(
					normalizedShape,
					normalizedColor,
					normalizedPrintFront,
					normalizedPrintBack,
					page,
					size
			);
			// 매 요청마다 전체 행을 스캔하는 SELECT COUNT(*)를 피하기 위해 totalElements == 0일 때만
			// SELECT 1 LIMIT 1(existsAnyItem)로 카탈로그 적재 여부를 확인한다.
			// 카탈로그가 적재된 상태의 결과 0건은 정상 빈 결과이므로 Redis에 캐싱해 반복 DB 조회를 막는다.
			if (localResult.totalElements() > 0 || itemRepository.existsAnyItem()) {
				cacheService.writeCache(cacheKey, localResult);
				return localResult;
			}
			// 카탈로그 자체가 비어 있는 초기 상태이면 비동기 초기 적재를 트리거하고 외부 API로 폴백한다.
			// 적재 완료 직후 로컬 검색 결과가 즉시 반영되어야 하므로 이 폴백 응답은 Redis에 저장하지 않는다.
			if (syncService != null) {
				syncService.triggerAsyncSyncIfEmpty();
			}
			return pillIdentificationClient.identify(
					normalizedShape,
					normalizedColor,
					normalizedPrintFront,
					normalizedPrintBack,
					page,
					size
			);
		}

		// 4. Mock 또는 비활성 모드에서는 클라이언트를 직접 호출해 응답하고 Redis에 캐싱한다.
		PageResponse<PillIdentifyItemResponse> result = pillIdentificationClient.identify(
				normalizedShape,
				normalizedColor,
				normalizedPrintFront,
				normalizedPrintBack,
				page,
				size
		);
		cacheService.writeCache(cacheKey, result);
		return result;
	}

	private boolean isLocalCatalogMode() {
		return properties != null && properties.isEnabled() && itemRepository != null;
	}

	private PageResponse<PillIdentifyItemResponse> searchLocalCatalog(
			String shape,
			String color,
			String printFront,
			String printBack,
			int page,
			int size
	) {
		PageRequest pageable = PageRequest.of(
				page,
				size,
				Sort.by(Sort.Order.asc("itemName"), Sort.Order.asc("itemSeq"))
		);
		Specification<PillIdentificationItem> spec = buildSearchSpecification(
				shape,
				color,
				printFront,
				printBack
		);
		Page<PillIdentificationItem> resultPage = itemRepository.findAll(spec, pageable);
		List<PillIdentifyItemResponse> content = resultPage.getContent().stream()
				.map(PillIdentificationItem::toResponse)
				.toList();
		return new PageResponse<>(
				content,
				resultPage.getNumber(),
				resultPage.getSize(),
				resultPage.getTotalElements(),
				resultPage.getTotalPages(),
				resultPage.hasNext()
		);
	}

	/**
	 * 외형 4종 조건을 동적 JPA Specification으로 조립한다.
	 * {@code LOWER(column) LIKE '%...%'} 조건을 사용해 {@code V5} 마이그레이션의 {@code pg_trgm} GIN 인덱스를
	 * 활용하며, 색상은 앞·뒤 이중색 정제를 모두 포괄하도록 {@code colorClass1}과 {@code colorClass2}를 OR로 결합한다.
	 */
	private Specification<PillIdentificationItem> buildSearchSpecification(
			String shape,
			String color,
			String printFront,
			String printBack
	) {
		return (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>(4);
			if (shape != null) {
				predicates.add(cb.like(
						cb.lower(root.get("drugShape")),
						toContainsPattern(shape),
						LIKE_ESCAPE_CHAR
				));
			}
			if (color != null) {
				String colorPattern = toContainsPattern(color);
				predicates.add(cb.or(
						cb.like(cb.lower(root.get("colorClass1")), colorPattern, LIKE_ESCAPE_CHAR),
						cb.like(cb.lower(root.get("colorClass2")), colorPattern, LIKE_ESCAPE_CHAR)
				));
			}
			if (printFront != null) {
				predicates.add(cb.like(
						cb.lower(root.get("printFront")),
						toContainsPattern(printFront),
						LIKE_ESCAPE_CHAR
				));
			}
			if (printBack != null) {
				predicates.add(cb.like(
						cb.lower(root.get("printBack")),
						toContainsPattern(printBack),
						LIKE_ESCAPE_CHAR
				));
			}
			return cb.and(predicates.toArray(Predicate[]::new));
		};
	}

	/**
	 * 사용자 입력 내 SQL LIKE 와일드카드({@code \}, {@code %}, {@code _})를 이스케이프해
	 * 의도치 않은 전체 매칭을 방지하는 대소문자 무시 부분 일치 패턴을 만든다.
	 */
	private static String toContainsPattern(String raw) {
		String lower = raw.toLowerCase(Locale.ROOT);
		String escaped = lower
				.replace("\\", "\\\\")
				.replace("%", "\\%")
				.replace("_", "\\_");
		return "%" + escaped + "%";
	}

	private String normalizeNullable(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
