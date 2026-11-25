package com.yakieum.domain.drug.dto;

import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 의약품 상세 및 프로필 맞춤형 DUR·주의사항 응답 DTO (API_SPEC.md 6.2절).
 */
public record DrugDetailResponse(
		Long drugCacheId,
		String itemSeq,
		String itemName,
		String entpName,
		String etcOtcName,
		String mainIngredient,
		String chart,
		String cancelName,
		DrugDataSource dataSource,
		String efcyQesitm,
		String useMethodQesitm,
		String atpnWarnQesitm,
		String atpnQesitm,
		String intrcQesitm,
		String seQesitm,
		String depositMethodQesitm,
		String pnDocText,
		String itemImageUrl,
		DrugDurSummaryResponse durSummary,
		String consultationNotice,
		List<DrugWarningResponse> warnings,
		OffsetDateTime lastSyncedAt
) {

	/**
	 * 기존 14-인자 호출 호환용 보조 생성자.
	 */
	public DrugDetailResponse(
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
		this(
				drugCacheId,
				itemSeq,
				itemName,
				entpName,
				null,
				null,
				null,
				null,
				DrugDataSource.EASY_DRUG,
				efcyQesitm,
				useMethodQesitm,
				atpnWarnQesitm,
				atpnQesitm,
				intrcQesitm,
				seQesitm,
				depositMethodQesitm,
				null,
				itemImageUrl,
				null,
				DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE,
				warnings,
				lastSyncedAt
		);
	}

	public static DrugDetailResponse of(DrugCache drugCache, List<DrugWarningResponse> warnings) {
		return of(drugCache, null, warnings);
	}

	public static DrugDetailResponse of(
			DrugCache drugCache,
			DrugDurCache durCache,
			List<DrugWarningResponse> warnings
	) {
		return new DrugDetailResponse(
				drugCache.getId(),
				drugCache.getItemSeq(),
				drugCache.getItemName(),
				drugCache.getEntpName(),
				drugCache.getEtcOtcName(),
				drugCache.getMainIngredient(),
				drugCache.getChart(),
				drugCache.getCancelName(),
				drugCache.getDataSource(),
				drugCache.getEfcyQesitm(),
				drugCache.getUseMethodQesitm(),
				drugCache.getAtpnWarnQesitm(),
				drugCache.getAtpnQesitm(),
				drugCache.getIntrcQesitm(),
				drugCache.getSeQesitm(),
				drugCache.getDepositMethodQesitm(),
				drugCache.getPnDocText(),
				drugCache.getItemImageUrl(),
				DrugDurSummaryResponse.from(durCache),
				DrugSafetyWarningEvaluator.DEFAULT_CONSULTATION_NOTICE,
				warnings != null ? warnings : List.of(),
				drugCache.getLastSyncedAt()
		);
	}
}
