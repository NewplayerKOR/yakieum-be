package com.phillog.domain.drug.entity;

import com.phillog.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 식품의약품안전처 'e약은요(의약품개요정보)' 공공데이터 로컬 캐시 엔티티.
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

	@Column(name = "item_image_url", length = 500)
	private String itemImageUrl;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "raw_payload")
	private Map<String, Object> rawPayload;

	@Column(name = "last_synced_at", nullable = false)
	private OffsetDateTime lastSyncedAt;

	@Builder
	public DrugCache(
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
			Map<String, Object> rawPayload,
			OffsetDateTime lastSyncedAt
	) {
		this.itemSeq = itemSeq;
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
		this.lastSyncedAt = lastSyncedAt != null ? lastSyncedAt : OffsetDateTime.now();
	}

	/**
	 * 공공데이터 재동기화 시 의약품 상세 정보를 최신화한다.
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
}
