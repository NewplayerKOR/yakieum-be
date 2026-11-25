package com.yakieum.domain.medication.dto;

import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * 프로필별 복용 약물 등록 요청 DTO (API_SPEC.md 7.1절, 12절 Phase 10 하위 호환 확장).
 */
public record MedicationCreateRequest(
		@Size(max = 50, message = "식약처 품목기준코드는 50자 이하여야 합니다.")
		String itemSeq,

		@NotBlank(message = "표시 약품명은 필수입니다.")
		@Size(max = 200, message = "표시 약품명은 200자 이하여야 합니다.")
		String displayName,

		@Size(max = 50, message = "약물 그룹명은 50자 이하여야 합니다.")
		String groupName,

		@NotNull(message = "1회 복용량은 필수입니다.")
		@DecimalMin(value = "0.01", message = "1회 복용량은 0보다 커야 합니다.")
		BigDecimal dosageAmount,

		@NotNull(message = "복용 단위는 필수입니다.")
		DosageUnit dosageUnit,

		@DecimalMin(value = "0.00", message = "보유 총량은 0 이상이어야 합니다.")
		BigDecimal totalQuantity,

		@DecimalMin(value = "0.00", message = "잔여 수량은 0 이상이어야 합니다.")
		BigDecimal remainingQuantity,

		@Size(max = 500, message = "복약 지도 메모는 500자 이하여야 합니다.")
		String instructionsMemo,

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
	 * Phase 01~09 하위 호환용 생성자(PRN·투여경로 필드 미지정 시 기본값 적용).
	 */
	public MedicationCreateRequest(
			String itemSeq,
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo
	) {
		this(
				itemSeq,
				displayName,
				groupName,
				dosageAmount,
				dosageUnit,
				totalQuantity,
				remainingQuantity,
				instructionsMemo,
				false,
				null,
				null,
				null
		);
	}

	/**
	 * Phase 10~12 하위 호환용 생성자(투여경로 미지정 시 기본값 ORAL 적용).
	 */
	public MedicationCreateRequest(
			String itemSeq,
			String displayName,
			String groupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			BigDecimal totalQuantity,
			BigDecimal remainingQuantity,
			String instructionsMemo,
			Boolean prn,
			Integer minIntervalHours,
			Integer maxDailyDoses
	) {
		this(
				itemSeq,
				displayName,
				groupName,
				dosageAmount,
				dosageUnit,
				totalQuantity,
				remainingQuantity,
				instructionsMemo,
				prn,
				minIntervalHours,
				maxDailyDoses,
				null
		);
	}
}
