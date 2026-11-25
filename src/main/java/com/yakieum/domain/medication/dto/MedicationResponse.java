package com.yakieum.domain.medication.dto;

import com.yakieum.domain.drug.dto.DrugWarningResponse;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 프로필별 복용 약물 상세·목록 응답 DTO (API_SPEC.md 7.1~7.2절, 12절 Phase 10 하위 호환 확장).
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

	private static final BigDecimal LOW_STOCK_MULTIPLIER = BigDecimal.valueOf(3);

	/**
	 * Phase 01~09 하위 호환용 생성자(PRN·소진 예측 필드 기본값 적용).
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
	 * Phase 10~12 하위 호환용 생성자(투여경로 기본값 ORAL 적용).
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

	public static MedicationResponse of(Medication medication, List<DrugWarningResponse> warnings) {
		return of(medication, warnings, null, null, null);
	}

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
	 * 잔여 수량이 1회 복용량의 3회분 이하(remainingQuantity <= dosageAmount * 3)인지 판정한다.
	 */
	public static boolean isLowStock(BigDecimal remainingQuantity, BigDecimal dosageAmount) {
		if (remainingQuantity == null || dosageAmount == null) {
			return false;
		}
		BigDecimal threshold = dosageAmount.multiply(LOW_STOCK_MULTIPLIER);
		return remainingQuantity.compareTo(threshold) <= 0;
	}
}
