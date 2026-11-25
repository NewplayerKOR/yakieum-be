package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import com.yakieum.domain.medication.entity.AdministrationRoute;
import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.schedule.entity.MealTiming;
import com.yakieum.domain.schedule.entity.TimeSlot;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 일간 복약 체크리스트 개별 복약 기록 항목 DTO (API_SPEC.md 9.1절).
 */
public record IntakeLogItemResponse(
		Long logId,
		Long scheduleId,
		Long medicationId,
		String medicationDisplayName,
		String medicationGroupName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		AdministrationRoute administrationRoute,
		TimeSlot timeSlot,
		MealTiming mealTiming,
		OffsetDateTime scheduledDateTime,
		IntakeStatus status,
		OffsetDateTime actualTakenAt,
		String checkedByUserName,
		int snoozeCount,
		OffsetDateTime nextSnoozeAt,
		String note
) {

	/**
	 * Phase 01~12 하위 호환용 생성자(투여경로 기본값 ORAL 적용).
	 */
	public IntakeLogItemResponse(
			Long logId,
			Long scheduleId,
			Long medicationId,
			String medicationDisplayName,
			String medicationGroupName,
			BigDecimal dosageAmount,
			DosageUnit dosageUnit,
			TimeSlot timeSlot,
			MealTiming mealTiming,
			OffsetDateTime scheduledDateTime,
			IntakeStatus status,
			OffsetDateTime actualTakenAt,
			String checkedByUserName,
			int snoozeCount,
			OffsetDateTime nextSnoozeAt,
			String note
	) {
		this(
				logId,
				scheduleId,
				medicationId,
				medicationDisplayName,
				medicationGroupName,
				dosageAmount,
				dosageUnit,
				AdministrationRoute.ORAL,
				timeSlot,
				mealTiming,
				scheduledDateTime,
				status,
				actualTakenAt,
				checkedByUserName,
				snoozeCount,
				nextSnoozeAt,
				note
		);
	}

	public static IntakeLogItemResponse from(IntakeLog log) {
		return new IntakeLogItemResponse(
				log.getId(),
				log.getSchedule().getId(),
				log.getMedication().getId(),
				log.getMedication().getDisplayName(),
				log.getMedication().getGroupName(),
				log.getMedication().getDosageAmount(),
				log.getMedication().getDosageUnit(),
				log.getMedication().getAdministrationRoute() != null
						? log.getMedication().getAdministrationRoute()
						: AdministrationRoute.ORAL,
				log.getSchedule().getTimeSlot(),
				log.getSchedule().getMealTiming(),
				log.getScheduledDateTime(),
				log.getStatus(),
				log.getActualTakenAt(),
				log.getCheckedByUser() != null ? log.getCheckedByUser().getName() : null,
				log.getSnoozeCount(),
				log.getNextSnoozeAt(),
				log.getNote()
		);
	}
}
