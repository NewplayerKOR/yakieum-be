package com.yakieum.domain.medication.dto;

import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 프로필별 복용 약물 부분 수정 요청 DTO (API_SPEC.md 7.2절, 12절 Phase 10 하위 호환 확장).
 */
public record MedicationUpdateRequest(
		@Size(max = 200, message = "표시 약품명은 200자 이하여야 합니다.")
		String displayName,

		@Size(max = 50, message = "약물 그룹명은 50자 이하여야 합니다.")
		String groupName,

		@DecimalMin(value = "0.01", message = "1회 복용량은 0보다 커야 합니다.")
		BigDecimal dosageAmount,

		DosageUnit dosageUnit,

		@DecimalMin(value = "0.00", message = "보유 총량은 0 이상이어야 합니다.")
		BigDecimal totalQuantity,

		@DecimalMin(value = "0.00", message = "잔여 수량은 0 이상이어야 합니다.")
		BigDecimal remainingQuantity,

		@Size(max = 500, message = "복약 지도 메모는 500자 이하여야 합니다.")
		String instructionsMemo,

		Boolean active,

		Boolean prn,

		@Min(value = 1, message = "PRN 최소 복용 간격은 1시간 이상이어야 합니다.")
		@Max(value = 72, message = "PRN 최소 복용 간격은 72시간 이하여야 합니다.")
		Integer minIntervalHours,

		@Min(value = 1, message = "PRN 1일 최대 복용 횟수는 1회 이상이어야 합니다.")
		@Max(value = 24, message = "PRN 1일 최대 복용 횟수는 24회 이하여야 합니다.")
		Integer maxDailyDoses,

		AdministrationRoute administrationRoute
) {

	/**
	 * Phase 01~09 하위 호환용 생성자(PRN·투여경로 필드 미지정 시 기존 값 유지).
	 */
	public MedicationUpdateRequest(
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo,
			Boolean active
	) {
		this(
				displayName,
				groupName,
				dosageAmount,
				dosageUnit,
				totalQuantity,
				remainingQuantity,
				instructionsMemo,
				active,
				null,
				null,
				null,
				null
		);
	}

	/**
	 * Phase 10~12 하위 호환용 생성자(투여경로 미지정 시 기존 값 유지).
	 */
	public MedicationUpdateRequest(
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo,
			Boolean active,
			Boolean prn,
			Integer minIntervalHours,
			Integer maxDailyDoses
	) {
		this(
				displayName,
				groupName,
				dosageAmount,
				dosageUnit,
				totalQuantity,
				remainingQuantity,
				instructionsMemo,
				active,
				prn,
				minIntervalHours,
				maxDailyDoses,
				null
		);
	}
}
