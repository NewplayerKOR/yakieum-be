package com.yakieum.domain.medication.dto;

import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.schedule.entity.TimeSlot;
import java.math.BigDecimal;
import java.util.List;

/**
 * OCR 엔진에서 추출된 개별 처방 약품 후보 정보를 담는 내부 전송 모델이다.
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
