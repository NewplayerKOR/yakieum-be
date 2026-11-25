package com.yakieum.domain.medication.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 약물 재처방·리필 등록 요청 DTO (API_SPEC.md 12.4절).
 */
public record MedicationRefillRequest(
		@NotNull(message = "추가 수량은 필수입니다.")
		@DecimalMin(value = "0.01", message = "추가 수량은 0보다 커야 합니다.")
		BigDecimal addedQuantity,

		Boolean updateTotalQuantity,

		@Size(max = 500, message = "리필 메모는 500자 이하여야 합니다.")
		String memo
) {

	public boolean resolveUpdateTotalQuantity() {
		return updateTotalQuantity == null || updateTotalQuantity;
	}
}
