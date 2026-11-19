package com.phillog.domain.drug.service;

import com.phillog.domain.drug.client.PillIdentificationClient;
import com.phillog.domain.drug.dto.PillIdentifyItemResponse;
import com.phillog.global.common.PageResponse;
import com.phillog.global.error.BusinessException;
import com.phillog.global.error.ErrorCode;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 식약처 낱알 식별 검색 비즈니스 로직 및 Redis 6시간 Fail-Open 캐싱을 담당하는 서비스 (SRS.md 5.14절, API_SPEC.md 14.1절).
 */
@Service
@RequiredArgsConstructor
public class PillIdentificationService {

	private static final int MAX_PAGE_SIZE = 50;

	private final PillIdentificationClient pillIdentificationClient;
	private final PillIdentificationCacheService cacheService;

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

	private String normalizeNullable(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim();
	}
}
