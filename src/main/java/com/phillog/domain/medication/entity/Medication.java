package com.phillog.domain.medication.entity;

import com.phillog.domain.drug.entity.DrugCache;
import com.phillog.domain.profile.entity.Profile;
import com.phillog.global.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 특정 프로필이 복용 중인 개별 의약품/영양제 및 잔여 수량 엔티티.
 */
@Getter
@Entity
@Table(
		name = "medications",
		indexes = {
				@Index(name = "idx_medications_profile_active", columnList = "profile_id, active"),
				@Index(name = "idx_medications_profile_active_group", columnList = "profile_id, active, group_name")
		}
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Medication extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "profile_id", nullable = false)
	private Profile profile;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "drug_cache_id")
	private DrugCache drugCache;

	@Column(name = "display_name", nullable = false, length = 200)
	private String displayName;

	@Column(name = "group_name", length = 50)
	private String groupName;

	@Column(name = "dosage_amount", nullable = false, precision = 10, scale = 2)
	private BigDecimal dosageAmount = new BigDecimal("1.00");

	@Enumerated(EnumType.STRING)
	@Column(name = "dosage_unit", nullable = false, length = 30)
	private DosageUnit dosageUnit = DosageUnit.TABLET;

	@Column(name = "total_quantity", precision = 10, scale = 2)
	private BigDecimal totalQuantity;

	@Column(name = "remaining_quantity", precision = 10, scale = 2)
	private BigDecimal remainingQuantity;

	@Column(name = "instructions_memo", length = 500)
	private String instructionsMemo;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Builder
	public Medication(
			Profile profile,
			DrugCache drugCache,
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo,
			Boolean active
	) {
		this.profile = profile;
		this.drugCache = drugCache;
		this.displayName = displayName;
		this.groupName = groupName;
		this.dosageAmount = dosageAmount != null ? dosageAmount : new BigDecimal("1.00");
		this.dosageUnit = dosageUnit != null ? dosageUnit : DosageUnit.TABLET;
		this.totalQuantity = totalQuantity;
		this.remainingQuantity = remainingQuantity;
		this.instructionsMemo = instructionsMemo;
		this.active = active != null ? active : true;
	}

	/**
	 * 복용 완료(TAKEN) 체크 시 1회 복용량만큼 잔여 수량을 차감한다 (최소 0 유지).
	 */
	public void deductQuantity() {
		if (this.remainingQuantity != null && this.dosageAmount != null) {
			BigDecimal subtracted = this.remainingQuantity.subtract(this.dosageAmount);
			this.remainingQuantity = subtracted.compareTo(BigDecimal.ZERO) < 0
					? new BigDecimal("0.00")
					: subtracted;
		}
	}

	/**
	 * 복용 완료 취소(롤백) 시 차감했던 1회 복용량만큼 잔여 수량을 복원한다.
	 */
	public void restoreQuantity() {
		if (this.remainingQuantity != null && this.dosageAmount != null) {
			this.remainingQuantity = this.remainingQuantity.add(this.dosageAmount);
		}
	}

	/**
	 * 복용 약물 정보를 수정한다.
	 */
	public void updateMedication(
			String displayName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo,
			Boolean active
	) {
		if (displayName != null && !displayName.isBlank()) {
			this.displayName = displayName;
		}
		if (dosageAmount != null) {
			this.dosageAmount = dosageAmount;
		}
		if (dosageUnit != null) {
			this.dosageUnit = dosageUnit;
		}
		if (totalQuantity != null) {
			this.totalQuantity = totalQuantity;
		}
		if (remainingQuantity != null) {
			this.remainingQuantity = remainingQuantity;
		}
		if (instructionsMemo != null) {
			this.instructionsMemo = instructionsMemo;
		}
		if (active != null) {
			this.active = active;
		}
	}

	/**
	 * 복용 약물 그룹명을 부분 수정한다(null이면 유지, 빈/공백 문자열이면 그룹 지정을 해제한다).
	 */
	public void patchGroupName(String rawGroupName) {
		if (rawGroupName == null) {
			return;
		}
		this.groupName = rawGroupName.isBlank() ? null : rawGroupName.trim();
	}

	/**
	 * 약물 복용을 중단(비활성화) 처리한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
