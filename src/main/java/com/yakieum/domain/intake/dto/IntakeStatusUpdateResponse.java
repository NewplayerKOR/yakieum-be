package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.medication.dto.MedicationResponse;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 단건 복약 상태 변경 결과 응답 DTO이다 (API_SPEC.md 9.2절).
 *
 * <p>{@code PENDING} 롤백 시 {@code actualTakenAt}, {@code checkedByUserId}, {@code checkedByUserName}은 {@code null}로 초기화된다.
 * {@code medicationRemainingQuantity}는 재고 미추적 약물이면 {@code null}이며, {@code lowStockWarning}은 잔여 수량 3회분 이하 여부를 나타낸다.
 */
public record IntakeStatusUpdateResponse(
		Long logId,
		IntakeStatus previousStatus,
		IntakeStatus currentStatus,
		OffsetDateTime actualTakenAt,
		Long checkedByUserId,
		String checkedByUserName,
		BigDecimal medicationRemainingQuantity,
		boolean lowStockWarning
) {

	/**
	 * 상태 전이 직후의 {@link IntakeLog}와 직전 상태({@code previousStatus})로부터 응답 DTO를 생성하고 잔여 수량 경고 여부를 계산한다.
	 */
	public static IntakeStatusUpdateResponse of(IntakeLog log, IntakeStatus previousStatus) {
		Medication medication = log.getMedication();
		return new IntakeStatusUpdateResponse(
				log.getId(),
				previousStatus,
				log.getStatus(),
				log.getActualTakenAt(),
				log.getCheckedByUser() != null ? log.getCheckedByUser().getId() : null,
				log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
				medication.getRemainingQuantity(),
				MedicationResponse.isLowStock(
						medication.getRemainingQuantity(),
						medication.getDosageAmount()
				)
		);
	}
}
