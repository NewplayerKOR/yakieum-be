package com.yakieum.domain.medication.entity;

import com.yakieum.domain.drug.entity.DrugCache;
import com.yakieum.domain.profile.entity.Profile;
import com.yakieum.global.common.BaseTimeEntity;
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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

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

	@Enumerated(EnumType.STRING)
	@ColumnDefault("'ORAL'")
	@Column(name = "administration_route", nullable = false, length = 30)
	private AdministrationRoute administrationRoute = AdministrationRoute.ORAL;

	@Column(name = "total_quantity", precision = 10, scale = 2)
	private BigDecimal totalQuantity;

	@Column(name = "remaining_quantity", precision = 10, scale = 2)
	private BigDecimal remainingQuantity;

	@Column(name = "instructions_memo", length = 500)
	private String instructionsMemo;

	@ColumnDefault("false")
	@Column(name = "prn", nullable = false)
	private boolean prn = false;

	@Column(name = "min_interval_hours")
	private Integer minIntervalHours;

	@Column(name = "max_daily_doses")
	private Integer maxDailyDoses;

	@Column(name = "last_low_stock_alert_date")
	private LocalDate lastLowStockAlertDate;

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
			AdministrationRoute administrationRoute,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo,
			Boolean prn,
			Integer minIntervalHours,
			Integer maxDailyDoses,
			LocalDate lastLowStockAlertDate,
			Boolean active
	) {
		this.profile = profile;
		this.drugCache = drugCache;
		this.displayName = displayName;
		this.groupName = groupName;
		this.dosageAmount = dosageAmount != null ? dosageAmount : new BigDecimal("1.00");
		this.dosageUnit = dosageUnit != null ? dosageUnit : DosageUnit.TABLET;
		this.administrationRoute = administrationRoute != null ? administrationRoute : AdministrationRoute.ORAL;
		this.totalQuantity = totalQuantity;
		this.remainingQuantity = remainingQuantity;
		this.instructionsMemo = instructionsMemo;
		this.prn = Boolean.TRUE.equals(prn);
		this.minIntervalHours = minIntervalHours;
		this.maxDailyDoses = maxDailyDoses;
		this.lastLowStockAlertDate = lastLowStockAlertDate;
		this.active = active != null ? active : true;
	}

	/**
	 * 복용 완료(TAKEN) 체크 시 1회 복용량만큼 잔여 수량을 차감한다 (최소 0 유지).
	 */
	public void deductQuantity() {
		deductQuantity(this.dosageAmount);
	}

	/**
	 * 지정된 복용량만큼 잔여 수량을 차감한다 (최소 0.00 유지).
	 */
	public void deductQuantity(BigDecimal amount) {
		if (this.remainingQuantity != null && amount != null) {
			BigDecimal subtracted = this.remainingQuantity.subtract(amount);
			this.remainingQuantity = subtracted.compareTo(BigDecimal.ZERO) < 0
					? new BigDecimal("0.00")
					: subtracted;
		}
	}

	/**
	 * 복용 완료 취소(롤백) 시 차감했던 1회 복용량만큼 잔여 수량을 복원한다.
	 */
	public void restoreQuantity() {
		restoreQuantity(this.dosageAmount);
	}

	/**
	 * 지정된 복용량만큼 잔여 수량을 복원한다.
	 */
	public void restoreQuantity(BigDecimal amount) {
		if (this.remainingQuantity != null && amount != null) {
			this.remainingQuantity = this.remainingQuantity.add(amount);
		}
	}

	/**
	 * PRN(필요시 복용) 설정 및 안전 가드 파라미터를 부분 수정한다.
	 */
	public void updatePrnSettings(Boolean prn, Integer minIntervalHours, Integer maxDailyDoses) {
		if (prn != null) {
			this.prn = prn;
		}
		if (minIntervalHours != null) {
			this.minIntervalHours = minIntervalHours;
		}
		if (maxDailyDoses != null) {
			this.maxDailyDoses = maxDailyDoses;
		}
	}

	/**
	 * 약물 재처방·리필 수량을 잔여 수량(및 선택적으로 보유 총량)에 가산하고 소진 임박 알림 발송 이력을 리셋한다.
	 */
	public BigDecimal applyRefill(BigDecimal addedQuantity, boolean updateTotalQuantity) {
		BigDecimal baseRemaining = this.remainingQuantity != null ? this.remainingQuantity : BigDecimal.ZERO;
		this.remainingQuantity = baseRemaining.add(addedQuantity);
		if (updateTotalQuantity) {
			BigDecimal baseTotal = this.totalQuantity != null ? this.totalQuantity : BigDecimal.ZERO;
			this.totalQuantity = baseTotal.add(addedQuantity);
		}
		this.lastLowStockAlertDate = null;
		return this.remainingQuantity;
	}

	/**
	 * 소진 임박 알림(LOW_STOCK_ALERT) 발송 일자를 기록한다.
	 */
	public void markLowStockAlertSent(LocalDate alertDate) {
		this.lastLowStockAlertDate = alertDate;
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
	 * 복용 약물 투여경로를 부분 수정한다(null이면 기존 값을 유지한다).
	 */
	public void updateAdministrationRoute(AdministrationRoute administrationRoute) {
		if (administrationRoute != null) {
			this.administrationRoute = administrationRoute;
		}
	}

	/**
	 * 약물 복용을 중단(비활성화) 처리한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
