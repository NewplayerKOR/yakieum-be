package com.yakieum.domain.drug.entity;

import com.yakieum.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.OffsetDateTime;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 식품의약품안전처 e약은요(DrbEasyDrugInfoService)와 제품 허가정보(DrugPrdtPrmsnInfoService08) 공공데이터를
 * 통합 보관하는 L2 PostgreSQL 로컬 캐시 엔티티이다.
 *
 * <p>PostgreSQL 환경에서 외부 API 장애 시 {@code item_name} 부분 문자열 폴백 검색({@code LIKE '%keyword%'})
 * 성능을 보장하기 위해 {@code V2__add_drug_caches_pg_trgm_index.sql} Flyway 마이그레이션으로 {@code pg_trgm} 확장과
 * GIN 인덱스({@code idx_drug_caches_item_name_trgm}, {@code idx_drug_caches_item_name_lower_trgm})가 적용되어 있다.
 */
@Getter
@Entity
@Table(
		name = "drug_caches",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_drug_caches_item_seq", columnNames = {"item_seq"})
		},
		indexes = {
				@Index(name = "idx_drug_caches_item_name", columnList = "item_name")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DrugCache extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "item_seq", nullable = false, length = 50)
	private String itemSeq;

	@Column(name = "item_name", nullable = false, length = 300)
	private String itemName;

	@Column(name = "entp_name", length = 200)
	private String entpName;

	@Column(name = "etc_otc_name", length = 50)
	private String etcOtcName;

	@Column(name = "chart", columnDefinition = "TEXT")
	private String chart;

	@Column(name = "main_ingredient", columnDefinition = "TEXT")
	private String mainIngredient;

	@Column(name = "cancel_name", length = 50)
	private String cancelName;

	@Enumerated(EnumType.STRING)
	@ColumnDefault("'EASY_DRUG'")
	@Column(name = "data_source", nullable = false, length = 30)
	private DrugDataSource dataSource = DrugDataSource.EASY_DRUG;

	@Column(name = "efcy_qesitm", columnDefinition = "TEXT")
	private String efcyQesitm;

	@Column(name = "use_method_qesitm", columnDefinition = "TEXT")
	private String useMethodQesitm;

	@Column(name = "atpn_warn_qesitm", columnDefinition = "TEXT")
	private String atpnWarnQesitm;

	@Column(name = "atpn_qesitm", columnDefinition = "TEXT")
	private String atpnQesitm;

	@Column(name = "intrc_qesitm", columnDefinition = "TEXT")
	private String intrcQesitm;

	@Column(name = "se_qesitm", columnDefinition = "TEXT")
	private String seQesitm;

	@Column(name = "deposit_method_qesitm", columnDefinition = "TEXT")
	private String depositMethodQesitm;

	@Column(name = "pn_doc_text", columnDefinition = "TEXT")
	private String pnDocText;

	@Column(name = "item_image_url", length = 500)
	private String itemImageUrl;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "raw_payload")
	private Map<String, Object> rawPayload;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "permit_raw_payload")
	private Map<String, Object> permitRawPayload;

	@Column(name = "last_synced_at", nullable = false)
	private OffsetDateTime lastSyncedAt;

	@Column(name = "permit_synced_at")
	private OffsetDateTime permitSyncedAt;

	@Builder
	public DrugCache(
			String itemSeq,
			String itemName,
			String entpName,
			String etcOtcName,
			String chart,
			String mainIngredient,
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
			Map<String, Object> rawPayload,
			Map<String, Object> permitRawPayload,
			OffsetDateTime lastSyncedAt,
			OffsetDateTime permitSyncedAt
	) {
		this.itemSeq = itemSeq;
		this.itemName = itemName;
		this.entpName = entpName;
		this.etcOtcName = etcOtcName;
		this.chart = chart;
		this.mainIngredient = mainIngredient;
		this.cancelName = cancelName;
		this.dataSource = dataSource != null ? dataSource : DrugDataSource.EASY_DRUG;
		this.efcyQesitm = efcyQesitm;
		this.useMethodQesitm = useMethodQesitm;
		this.atpnWarnQesitm = atpnWarnQesitm;
		this.atpnQesitm = atpnQesitm;
		this.intrcQesitm = intrcQesitm;
		this.seQesitm = seQesitm;
		this.depositMethodQesitm = depositMethodQesitm;
		this.pnDocText = pnDocText;
		this.itemImageUrl = itemImageUrl;
		this.rawPayload = rawPayload;
		this.permitRawPayload = permitRawPayload;
		this.lastSyncedAt = lastSyncedAt != null ? lastSyncedAt : OffsetDateTime.now();
		this.permitSyncedAt = permitSyncedAt;
	}

	/**
	 * e약은요 단일 출처 재동기화 시 의약품 상세 문구와 원본 JSON을 최신화하고 동기화 시각을 갱신한다.
	 */
	public void updateSyncedData(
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
			Map<String, Object> rawPayload
	) {
		this.itemName = itemName;
		this.entpName = entpName;
		this.efcyQesitm = efcyQesitm;
		this.useMethodQesitm = useMethodQesitm;
		this.atpnWarnQesitm = atpnWarnQesitm;
		this.atpnQesitm = atpnQesitm;
		this.intrcQesitm = intrcQesitm;
		this.seQesitm = seQesitm;
		this.depositMethodQesitm = depositMethodQesitm;
		this.itemImageUrl = itemImageUrl;
		this.rawPayload = rawPayload;
		this.lastSyncedAt = OffsetDateTime.now();
	}

	/**
	 * 제품 허가정보(DrugPrdtPrmsnInfoService08)와 e약은요(DrbEasyDrugInfoService) 하이브리드 동기화 결과를 반영한다.
	 * 부분 응답이나 한쪽 출처 누락 시 기존 원본 JSON과 허가 동기화 시각이 유실되지 않도록 non-null 값만 덮어쓴다.
	 */
	public void updateHybridSyncedData(
			String itemName,
			String entpName,
			String etcOtcName,
			String chart,
			String mainIngredient,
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
			Map<String, Object> rawPayload,
			Map<String, Object> permitRawPayload,
			OffsetDateTime permitSyncedAt
	) {
		this.itemName = itemName;
		this.entpName = entpName;
		this.etcOtcName = etcOtcName;
		this.chart = chart;
		this.mainIngredient = mainIngredient;
		this.cancelName = cancelName;
		this.dataSource = dataSource != null ? dataSource : DrugDataSource.EASY_DRUG;
		this.efcyQesitm = efcyQesitm;
		this.useMethodQesitm = useMethodQesitm;
		this.atpnWarnQesitm = atpnWarnQesitm;
		this.atpnQesitm = atpnQesitm;
		this.intrcQesitm = intrcQesitm;
		this.seQesitm = seQesitm;
		this.depositMethodQesitm = depositMethodQesitm;
		this.pnDocText = pnDocText;
		this.itemImageUrl = itemImageUrl;
		if (rawPayload != null) {
			this.rawPayload = rawPayload;
		}
		if (permitRawPayload != null) {
			this.permitRawPayload = permitRawPayload;
		}
		OffsetDateTime now = OffsetDateTime.now();
		this.lastSyncedAt = now;
		if (permitSyncedAt != null) {
			this.permitSyncedAt = permitSyncedAt;
		}
	}

	/**
	 * Tier 1(검색) 또는 Tier 2(DUR 사전 점검·약물 등록)에서 식별 메타데이터만 적재되어 상세 본문과 원본 payload가
	 * 아직 동기화되지 않은 경량 요약 상태인지 판별한다. Tier 3 상세 조회 시 외부 병렬 동기화 여부를 결정하는 기준이 된다.
	 */
	public boolean isLightweightSummary() {
		return permitSyncedAt == null
				&& rawPayload == null
				&& permitRawPayload == null
				&& !hasText(efcyQesitm)
				&& !hasText(useMethodQesitm)
				&& !hasText(atpnWarnQesitm)
				&& !hasText(atpnQesitm)
				&& !hasText(intrcQesitm)
				&& !hasText(seQesitm)
				&& !hasText(depositMethodQesitm)
				&& !hasText(pnDocText);
	}

	/**
	 * 허가 목록(Tier 1/2)에서 수신한 경량 식별 메타데이터를 반영한다.
	 * 이미 상세 동기화나 e약은요로 채워진 정보를 훼손하지 않도록, {@code itemName}을 제외한 속성은 기존 값이 비어 있을 때만 보강한다.
	 */
	public void updateLightweightSummary(
			String itemName,
			String entpName,
			String etcOtcName,
			String mainIngredient,
			String cancelName,
			String itemImageUrl
	) {
		if (hasText(itemName)) {
			this.itemName = itemName.trim();
		}
		if (!hasText(this.entpName) && hasText(entpName)) {
			this.entpName = entpName.trim();
		}
		if (!hasText(this.etcOtcName) && hasText(etcOtcName)) {
			this.etcOtcName = etcOtcName.trim();
		}
		if (!hasText(this.mainIngredient) && hasText(mainIngredient)) {
			this.mainIngredient = mainIngredient.trim();
		}
		if (!hasText(this.cancelName) && hasText(cancelName)) {
			this.cancelName = cancelName.trim();
		}
		if (!hasText(this.itemImageUrl) && hasText(itemImageUrl)) {
			this.itemImageUrl = itemImageUrl.trim();
		}
		this.lastSyncedAt = OffsetDateTime.now();
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
