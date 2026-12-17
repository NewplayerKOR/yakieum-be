package com.yakieum.domain.drug.dto;

import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.drug.entity.DrugDataSource;
import com.yakieum.domain.drug.entity.DrugDurCache;
import com.yakieum.domain.drug.service.DrugSafetyWarningEvaluator;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 의약품 상세 정보(허가정보·e약은요 통합 본문), DUR 안전성 요약, 프로필 맞춤형 주의 경고 목록을 담는 응답 DTO이다 (API_SPEC.md 6.2절).
 * 의약학적 책임 고지를 위해 {@code consultationNotice}에는 항상 기본 전문가 상담 안내 문구를 포함한다.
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
	 * 허가정보·DUR 필드 확장 이전의 14인자 호출 코드와 테스트 호환성을 유지하기 위한 보조 생성자이다.
	 * 확장 필드는 null로 두고 출처는 {@link DrugDataSource#EASY_DRUG}, 상담 안내 문구는 기본값으로 채운다.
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

	/**
	 * DUR 캐시 없이 의약품 캐시와 경고 목록만으로 상세 응답을 생성한다.
	 */
	public static DrugDetailResponse of(DrugCache drugCache, List<DrugWarningResponse> warnings) {
		return of(drugCache, null, warnings);
	}

	/**
	 * 의약품 캐시, DUR 캐시, 맞춤형 경고 목록을 조합해 상세 응답을 생성한다.
	 * {@code durCache}가 null이면 {@code durSummary}는 null로 두고, {@code warnings}가 null이면 빈 리스트로 정규화한다.
	 */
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
