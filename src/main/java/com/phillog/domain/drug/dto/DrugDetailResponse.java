package com.phillog.domain.drug.dto;

import com.phillog.domain.drug.entity.DrugCache;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 의약품 상세 및 프로필 맞춤형 주의사항 응답 DTO (API_SPEC.md 6.2절).
 */
public record DrugDetailResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String entpName,
		String efcyQesitm,
		String useMethodQesitm,
		String atpnWarnQesitm,
		String atpnQesitm,
		String intrcQesitm,
		String seQesitm,
		String depositMethodQesitm,
		String itemImageUrl,
		List<DrugWarningResponse> warnings,
		OffsetDateTime lastSyncedAt
) {

	public static DrugDetailResponse of(DrugCache drugCache, List<DrugWarningResponse> warnings) {
		return new DrugDetailResponse(
				drugCache.getId(),
				drugCache.getItemSeq(),
				drugCache.getItemName(),
				drugCache.getEntpName(),
				drugCache.getEfcyQesitm(),
				drugCache.getUseMethodQesitm(),
				drugCache.getAtpnWarnQesitm(),
				drugCache.getAtpnQesitm(),
				drugCache.getIntrcQesitm(),
				drugCache.getSeQesitm(),
				drugCache.getDepositMethodQesitm(),
				drugCache.getItemImageUrl(),
				warnings != null ? warnings : List.of(),
				drugCache.getLastSyncedAt()
		);
	}
}
