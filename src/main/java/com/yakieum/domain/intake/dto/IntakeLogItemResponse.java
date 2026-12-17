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
 * 일간 복약 체크리스트의 개별 복약 기록 항목 DTO이다 (API_SPEC.md 9.1절).
 *
 * <p>{@code actualTakenAt}과 {@code checkedByUserName}은 미체크 상태이거나 작성자 참조가 해제된 경우 {@code null}이며,
 * {@code nextSnoozeAt}은 다시 알림({@code SNOOZED}) 설정 시에만 값이 채워진다.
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
	 * 투여경로({@code administrationRoute})를 생략하는 호출부 호환용 보조 생성자이다.
	 * {@code administrationRoute}를 기본값 {@link AdministrationRoute#ORAL}로 위임 설정한다.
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

	/**
	 * {@link IntakeLog} 엔티티를 체크리스트 항목 DTO로 변환한다.
	 * 연관 약물의 {@code administrationRoute}가 {@code null}이면 {@link AdministrationRoute#ORAL}로 보정한다.
	 */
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
