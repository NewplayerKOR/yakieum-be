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
 * 식약처 낱알 식별 검색 비즈니스 로직 및 Redis 6시간 Fail-Open 캐싱을 담당하는 서비스 (SRS.md 5.14절, API_SPEC.md 14.1절).
 *
 * <p>실연동 모드({@code MFDS_PILL_ID_ENABLED=true})에서는 로컬 카탈로그 DB({@code pill_identification_items})에서
 * 외형 4종 조건을 SQL로 정확히 필터링·페이징하고, Mock 모드에서는 기존 {@link PillIdentificationClient}를 호출한다.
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
	 * 기존 단위 테스트 호환용 2-인자 생성자.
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

		if (isLocalCatalogMode()) {
			PageResponse<PillIdentifyItemResponse> localResult = searchLocalCatalog(
					normalizedShape,
					normalizedColor,
					normalizedPrintFront,
					normalizedPrintBack,
					page,
					size
			);
			if (localResult.totalElements() > 0 || itemRepository.existsAnyItem()) {
				cacheService.writeCache(cacheKey, localResult);
				return localResult;
			}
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
