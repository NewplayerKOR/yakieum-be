package com.phillog.domain.medication.dto;

import com.phillog.domain.drug.dto.DrugWarningResponse;
import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.util.List;

/**
 * 프로필별 복용 약물 상세·목록 응답 DTO (API_SPEC.md 7.1~7.2절).
 */
public record MedicationResponse(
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

	private static final BigDecimal LOW_STOCK_MULTIPLIER = BigDecimal.valueOf(3);

	public static MedicationResponse of(Medication medication, List<DrugWarningResponse> warnings) {
		return new MedicationResponse(
				medication.getId(),
				medication.getProfile().getId(),
				MedicationDrugInfoResponse.from(medication.getDrugCache()),
				medication.getDisplayName(),
				medication.getGroupName(),
				medication.getDosageAmount(),
				medication.getDosageUnit(),
				medication.getTotalQuantity(),
				medication.getRemainingQuantity(),
				isLowStock(medication.getRemainingQuantity(), medication.getDosageAmount()),
				medication.getInstructionsMemo(),
				medication.isActive(),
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
