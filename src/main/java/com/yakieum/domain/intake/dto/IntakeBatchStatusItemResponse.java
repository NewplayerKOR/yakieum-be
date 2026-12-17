package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;

/**
 * 다건 복약 상태 일괄 변경 결과의 개별 복약 기록 항목 DTO이다 (API_SPEC.md 9.2-1절).
 *
 * <p>{@code alreadyUpdated}가 {@code true}이면 이미 목표 상태와 동일해 상태 전이와 잔여 수량 변동을 멱등 건너뛴 항목이다.
 * {@code medicationRemainingQuantity}는 재고 미추적 약물이면 {@code null}이며, {@code lowStockWarning}은 3회분 이하 여부를 나타낸다.
 */
public record IntakeBatchStatusItemResponse(
		Long logId,
		IntakeStatus previousStatus,
		IntakeStatus currentStatus,
		boolean alreadyUpdated,
		BigDecimal medicationRemainingQuantity,
		boolean lowStockWarning
) {

	/**
	 * 상태 전이 직후의 복약 기록, 직전 상태, 멱등 건너뜀 여부로부터 개별 결과 항목 DTO를 생성하고 재고 경고 여부를 계산한다.
	 */
	public static IntakeBatchStatusItemResponse of(
			IntakeLog log,
			IntakeStatus previousStatus,
			boolean alreadyUpdated
	) {
		Medication medication = log.getMedication();
		return new IntakeBatchStatusItemResponse(
				log.getId(),
				previousStatus,
				log.getStatus(),
				alreadyUpdated,
				medication.getRemainingQuantity(),
				MedicationResponse.isLowStock(
						medication.getRemainingQuantity(),
						medication.getDosageAmount()
				)
		);
	}
}
