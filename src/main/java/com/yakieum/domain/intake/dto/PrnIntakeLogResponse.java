package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.PrnIntakeLog;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.medication.entity.Medication;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 필요시 복용(PRN) 기록 단건 응답 DTO이다 (API_SPEC.md 12.1~12.2절).
 *
 * <p>{@code safetyOverride}는 최소 복용 간격 또는 1일 최대 횟수 안전 가드를 {@code force=true}로 우회해 기록한 경우 {@code true}이다.
 * {@code remainingQuantity}는 재고 미추적 약물이면 {@code null}이다.
 */
public record PrnIntakeLogResponse(
		Long prnLogId,
		Long profileId,
		Long medicationId,
		String medicationName,
		String medicationGroupName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		AdministrationRoute administrationRoute,
		OffsetDateTime takenAt,
		String checkedByUserName,
		String note,
		boolean safetyOverride,
		BigDecimal remainingQuantity
) {

	/**
	 * 투여경로({@code administrationRoute})를 생략하는 호출부 호환용 보조 생성자이다.
	 * {@code administrationRoute}를 기본값 {@link AdministrationRoute#ORAL}로 위임 설정한다.
	 */
	public PrnIntakeLogResponse(
			Long prnLogId,
			Long profileId,
			Long medicationId,
			String medicationName,
			String medicationGroupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			OffsetDateTime takenAt,
			String checkedByUserName,
			String note,
			boolean safetyOverride,
			BigDecimal remainingQuantity
	) {
		this(
				prnLogId,
				profileId,
				medicationId,
				medicationName,
				medicationGroupName,
				dosageAmount,
				dosageUnit,
				AdministrationRoute.ORAL,
				takenAt,
				checkedByUserName,
				note,
				safetyOverride,
				remainingQuantity
		);
	}

	/**
	 * {@link PrnIntakeLog} 엔티티를 응답 DTO로 변환한다.
	 * 연관 약물의 {@code administrationRoute}가 {@code null}이면 {@link AdministrationRoute#ORAL}로 보정한다.
	 */
	public static PrnIntakeLogResponse from(PrnIntakeLog log) {
		Medication medication = log.getMedication();
		return new PrnIntakeLogResponse(
				log.getId(),
				log.getProfile().getId(),
				medication.getId(),
				medication.getDisplayName(),
				medication.getGroupName(),
				log.getDosageAmount(),
				medication.getDosageUnit(),
				medication.getAdministrationRoute() != null
						? medication.getAdministrationRoute()
						: AdministrationRoute.ORAL,
				log.getTakenAt(),
				log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
				log.getNote(),
				log.isSafetyOverride(),
				medication.getRemainingQuantity()
		);
	}
}
