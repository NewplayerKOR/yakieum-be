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
 * 특정 프로필이 복용 중인 개별 의약품·영양제의 용법, 투여경로, PRN 안전 가드 및 잔여 수량을 관리하는 엔티티이다.
 *
 * <p>식약처 공공데이터 연동 약품은 {@code drugCache}를 참조하고, 수기 입력 약물·영양제는 {@code drugCache}를
 * {@code null}로 유지한다. 기존 복용 기록({@code IntakeLog}) 이력을 보존하기 위해 물리 삭제 대신
 * {@code active = false} 비활성화(Soft Delete)로 복용 중단을 표현한다.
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

	// 수기 등록 약물·영양제는 null을 허용하며, 연결된 경우 DUR 안전 경고 평가 기준으로 활용한다.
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

	// PRN(필요시 복용) 여부와 과다 복용 방지를 위한 최소 복용 간격(시간)·1일 최대 복용 횟수 가드 값이다.
	@ColumnDefault("false")
	@Column(name = "prn", nullable = false)
	private boolean prn = false;

	@Column(name = "min_interval_hours")
	private Integer minIntervalHours;

	@Column(name = "max_daily_doses")
	private Integer maxDailyDoses;

	// 동일 일자 소진 임박 알림(LOW_STOCK_ALERT) 중복 발송을 막는 마지막 발송 일자이며, 리필 시 초기화된다.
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
	 * 복용 완료(TAKEN) 체크 시 1회 기본 복용량({@code dosageAmount})만큼 잔여 수량을 차감한다.
	 */
	public void deductQuantity() {
		deductQuantity(this.dosageAmount);
	}

	/**
	 * 지정된 복용량만큼 잔여 수량을 차감한다.
	 *
	 * <p>잔여 수량을 추적하지 않는 약물({@code remainingQuantity == null})이나 {@code amount == null}이면
	 * 변경하지 않으며, 차감 결과가 음수가 되면 재고 하한인 {@code 0.00}으로 보정한다.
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
	 * 복용 완료 취소(롤백) 시 차감했던 1회 기본 복용량({@code dosageAmount})만큼 잔여 수량을 복원한다.
	 */
	public void restoreQuantity() {
		restoreQuantity(this.dosageAmount);
	}

	/**
	 * 지정된 복용량만큼 잔여 수량을 복원한다(잔여 수량이 미설정이면 변경하지 않는다).
	 */
	public void restoreQuantity(BigDecimal amount) {
		if (this.remainingQuantity != null && amount != null) {
			this.remainingQuantity = this.remainingQuantity.add(amount);
		}
	}

	/**
	 * PRN(필요시 복용) 설정 및 안전 가드 파라미터를 부분 수정한다({@code null} 필드는 기존 값을 유지한다).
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
	 * 약물 재처방·리필 수량을 잔여 수량(및 선택적으로 보유 총량)에 가산하고 소진 임박 알림 발송 이력을 초기화한다.
	 *
	 * <p>기존 잔여 수량이나 보유 총량이 {@code null}이면 {@code 0}에서 시작해 가산한다.
	 * {@code lastLowStockAlertDate}를 {@code null}로 초기화하여 다음 소진 주기에서 알림이 다시 발송될 수 있게 한다.
	 *
	 * @param addedQuantity 리필로 추가할 양수 수량
	 * @param updateTotalQuantity {@code true}이면 {@code totalQuantity}에도 동일 수량을 함께 가산한다.
	 * @return 가산 후 갱신된 잔여 수량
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
	 * 소진 임박 알림(LOW_STOCK_ALERT) 발송 일자를 기록해 같은 날 중복 발송을 방지한다.
	 */
	public void markLowStockAlertSent(LocalDate alertDate) {
		this.lastLowStockAlertDate = alertDate;
	}

	/**
	 * 복용 약물의 핵심 정보를 부분 수정한다({@code null} 필드는 기존 값을 유지한다).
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
	 * 복용 약물 그룹명을 부분 수정한다({@code null}이면 기존 값을 유지하고, 빈·공백 문자열이면 그룹 지정을 해제한다).
	 */
	public void patchGroupName(String rawGroupName) {
		if (rawGroupName == null) {
			return;
		}
		this.groupName = rawGroupName.isBlank() ? null : rawGroupName.trim();
	}

	/**
	 * 복용 약물 투여경로를 부분 수정한다({@code null}이면 기존 값을 유지한다).
	 */
	public void updateAdministrationRoute(AdministrationRoute administrationRoute) {
		if (administrationRoute != null) {
			this.administrationRoute = administrationRoute;
		}
	}

	/**
	 * 복용 기록 보존을 위해 약물을 비활성화(Soft Delete) 상태로 전환한다.
	 */
	public void deactivate() {
		this.active = false;
	}
}
