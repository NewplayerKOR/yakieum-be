package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 프로필별 복용 약물 상세·목록 응답 DTO이다 (API_SPEC.md 7.1~7.2절, 12절).
 */
public record MedicationResponse(
		Long medicationId,
		Long profileId,
		MedicationDrugInfoResponse drugInfo,
		String displayName,
		String groupName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		AdministrationRoute administrationRoute,
		BigDecimal totalQuantity,
		BigDecimal remainingQuantity,
		boolean lowStockWarning,
		String instructionsMemo,
		boolean active,
		boolean prn,
		Integer minIntervalHours,
		Integer maxDailyDoses,
		BigDecimal estimatedDailyConsumption,
		Integer daysRemaining,
		LocalDate estimatedDepletionDate,
		List<DrugWarningResponse> warnings
) {

	// 소진 임박 경고(lowStockWarning) 판정에 적용하는 1회 복용량 기준 배수(3회분 이하)이다.
	private static final BigDecimal LOW_STOCK_MULTIPLIER = BigDecimal.valueOf(3);

	/**
	 * 투여경로·PRN·소진 예측 필드를 생략하는 기존 호출부 호환용 보조 생성자이다.
	 * 투여경로는 {@link AdministrationRoute#ORAL}, {@code prn}은 {@code false}, 나머지 확장 필드는 {@code null}로 초기화한다.
	 */
	public MedicationResponse(
			Long medicationId,
			Long profileId,
			MedicationDrugInfoResponse drugInfo,
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			boolean lowStockWarning,
			String instructionsMemo,
			boolean active,
			List<DrugWarningResponse> warnings
	) {
		this(
				medicationId,
				profileId,
				drugInfo,
				displayName,
				groupName,
				dosageAmount,
				dosageUnit,
				AdministrationRoute.ORAL,
				totalQuantity,
				remainingQuantity,
				lowStockWarning,
				instructionsMemo,
				active,
				false,
				null,
				null,
				null,
				null,
				null,
				warnings
		);
	}

	/**
	 * 투여경로 필드를 생략하는 기존 호출부 호환용 보조 생성자이다.
	 * {@code administrationRoute}를 기본값 {@link AdministrationRoute#ORAL}로 설정한다.
	 */
	public MedicationResponse(
			Long medicationId,
			Long profileId,
			MedicationDrugInfoResponse drugInfo,
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			boolean lowStockWarning,
			String instructionsMemo,
			boolean active,
			boolean prn,
			Integer minIntervalHours,
			Integer maxDailyDoses,
			BigDecimal estimatedDailyConsumption,
			Integer daysRemaining,
			LocalDate estimatedDepletionDate,
			List<DrugWarningResponse> warnings
	) {
		this(
				medicationId,
				profileId,
				drugInfo,
				displayName,
				groupName,
				dosageAmount,
				dosageUnit,
				AdministrationRoute.ORAL,
				totalQuantity,
				remainingQuantity,
				lowStockWarning,
				instructionsMemo,
				active,
				prn,
				minIntervalHours,
				maxDailyDoses,
				estimatedDailyConsumption,
				daysRemaining,
				estimatedDepletionDate,
				warnings
		);
	}

	/**
	 * 소진 예측치가 없는 경우(신규 약물 등록 직후 등) 약물 엔티티와 DUR 경고만으로 응답 DTO를 생성한다.
	 */
	public static MedicationResponse of(Medication medication, List<DrugWarningResponse> warnings) {
		return of(medication, warnings, null, null, null);
	}

	/**
	 * 약물 엔티티, DUR 경고 목록, 소진 예측치를 조합해 응답 DTO를 생성한다.
	 * {@code administrationRoute}가 {@code null}이면 {@link AdministrationRoute#ORAL}로, {@code warnings}가 {@code null}이면 빈 목록으로 보정한다.
	 */
	public static MedicationResponse of(
			Medication medication,
			List<DrugWarningResponse> warnings,
			BigDecimal estimatedDailyConsumption,
			Integer daysRemaining,
			LocalDate estimatedDepletionDate
	) {
		return new MedicationResponse(
				medication.getId(),
				medication.getProfile().getId(),
				MedicationDrugInfoResponse.from(medication.getDrugCache()),
				medication.getDisplayName(),
				medication.getGroupName(),
				medication.getDosageAmount(),
				medication.getDosageUnit(),
				medication.getAdministrationRoute() != null
						? medication.getAdministrationRoute()
						: AdministrationRoute.ORAL,
				medication.getTotalQuantity(),
				medication.getRemainingQuantity(),
				isLowStock(medication.getRemainingQuantity(), medication.getDosageAmount()),
				medication.getInstructionsMemo(),
				medication.isActive(),
				medication.isPrn(),
				medication.getMinIntervalHours(),
				medication.getMaxDailyDoses(),
				estimatedDailyConsumption,
				daysRemaining,
				estimatedDepletionDate,
				warnings != null ? warnings : List.of()
		);
	}

	/**
	 * 잔여 수량이 1회 복용량의 3회분 이하({@code remainingQuantity <= dosageAmount * 3})인지 판정한다.
	 * 둘 중 하나라도 {@code null}이면 재고 미추적으로 간주해 {@code false}를 반환한다.
	 */
	public static boolean isLowStock(BigDecimal remainingQuantity, BigDecimal dosageAmount) {
		if (remainingQuantity == null || dosageAmount == null) {
			return false;
		}
		BigDecimal threshold = dosageAmount.multiply(LOW_STOCK_MULTIPLIER);
		return remainingQuantity.compareTo(threshold) <= 0;
	}
}
