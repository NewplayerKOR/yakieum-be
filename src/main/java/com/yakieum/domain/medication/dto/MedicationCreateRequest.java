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
 * 프로필별 복용 약물 등록 요청 DTO이다 (API_SPEC.md 7.1절, 12절).
 *
 * <p>{@code itemSeq}를 생략하면 수기 등록 약물·영양제로 저장되며, {@code administrationRoute} 미지정 시
 * 엔티티 기본값 {@link AdministrationRoute#ORAL}이 적용된다. PRN 안전 가드({@code minIntervalHours} 1~72시간,
 * {@code maxDailyDoses} 1~24회)는 Bean Validation으로 범위를 검증한다.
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
	 * PRN 설정과 투여경로 필드를 생략하는 기존 호출부 호환용 보조 생성자이다.
	 * {@code prn}은 {@code false}, PRN 가드·투여경로 필드는 {@code null}로 위임한다.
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
	 * 투여경로 필드를 생략하는 기존 호출부 호환용 보조 생성자이다.
	 * {@code administrationRoute}를 {@code null}로 위임해 엔티티 기본값 {@link AdministrationRoute#ORAL}을 적용한다.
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
