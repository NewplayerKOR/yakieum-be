package com.phillog.domain.drug.entity;

import com.phillog.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 식약처 '의약품안전사용서비스(DUR)품목정보(DURPrdlstInfoService03)' 8대 임상 안전성 로컬 캐시 엔티티 (SRS.md 4.8절).
 */
@Getter
@Entity
@Table(
		name = "drug_dur_caches",
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_drug_dur_caches_item_seq", columnNames = {"item_seq"})
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DrugDurCache extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "item_seq", nullable = false, length = 50)
	private String itemSeq;

	@Column(name = "age_taboo_content", columnDefinition = "TEXT")
	private String ageTabooContent;

	@Column(name = "elderly_caution_content", columnDefinition = "TEXT")
	private String elderlyCautionContent;

	@Column(name = "pregnancy_taboo_content", columnDefinition = "TEXT")
	private String pregnancyTabooContent;

	@Column(name = "dosage_caution_content", columnDefinition = "TEXT")
	private String dosageCautionContent;

	@Column(name = "duration_caution_content", columnDefinition = "TEXT")
	private String durationCautionContent;

	@Column(name = "split_caution_content", columnDefinition = "TEXT")
	private String splitCautionContent;

	@Column(name = "efficacy_group_code", length = 100)
	private String efficacyGroupCode;

	@Column(name = "efficacy_group_name", length = 200)
	private String efficacyGroupName;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "contraindicated_items")
	private List<DurContraindicatedTarget> contraindicatedItems;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "raw_payload")
	private Map<String, Object> rawPayload;

	@Column(name = "last_synced_at", nullable = false)
	private OffsetDateTime lastSyncedAt;

	@Builder
	public DrugDurCache(
			String itemSeq,
			String ageTabooContent,
			String elderlyCautionContent,
			String pregnancyTabooContent,
			String dosageCautionContent,
			String durationCautionContent,
			String splitCautionContent,
			String efficacyGroupCode,
			String efficacyGroupName,
			List<DurContraindicatedTarget> contraindicatedItems,
			Map<String, Object> rawPayload,
			OffsetDateTime lastSyncedAt
	) {
		this.itemSeq = itemSeq;
		this.ageTabooContent = ageTabooContent;
		this.elderlyCautionContent = elderlyCautionContent;
		this.pregnancyTabooContent = pregnancyTabooContent;
		this.dosageCautionContent = dosageCautionContent;
		this.durationCautionContent = durationCautionContent;
		this.splitCautionContent = splitCautionContent;
		this.efficacyGroupCode = efficacyGroupCode;
		this.efficacyGroupName = efficacyGroupName;
		this.contraindicatedItems = contraindicatedItems;
		this.rawPayload = rawPayload;
		this.lastSyncedAt = lastSyncedAt != null ? lastSyncedAt : OffsetDateTime.now();
	}

	/**
	 * 식약처 DUR 8종 재동기화 시 최신 안전성 정보로 갱신한다.
	 */
	public void updateDurData(
			String ageTabooContent,
			String elderlyCautionContent,
			String pregnancyTabooContent,
			String dosageCautionContent,
			String durationCautionContent,
			String splitCautionContent,
			String efficacyGroupCode,
			String efficacyGroupName,
			List<DurContraindicatedTarget> contraindicatedItems,
			Map<String, Object> rawPayload
	) {
		this.ageTabooContent = ageTabooContent;
		this.elderlyCautionContent = elderlyCautionContent;
		this.pregnancyTabooContent = pregnancyTabooContent;
		this.dosageCautionContent = dosageCautionContent;
		this.durationCautionContent = durationCautionContent;
		this.splitCautionContent = splitCautionContent;
		this.efficacyGroupCode = efficacyGroupCode;
		this.efficacyGroupName = efficacyGroupName;
		this.contraindicatedItems = contraindicatedItems;
		this.rawPayload = rawPayload;
		this.lastSyncedAt = OffsetDateTime.now();
	}
}
