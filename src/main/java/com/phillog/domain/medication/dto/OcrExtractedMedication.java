package com.phillog.domain.medication.dto;

import com.phillog.domain.medication.entity.DosageUnit;
import com.phillog.domain.schedule.entity.TimeSlot;
import java.math.BigDecimal;
import java.util.List;

/**
 * OCR 엔진에서 추출된 개별 처방 약품 후보 모델.
 */
public record OcrExtractedMedication(
		String rawMedicationName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		Integer dailyDoseCount,
		Integer durationDays,
		List<TimeSlot> suggestedTimeSlots,
		Double confidence
) {
}
