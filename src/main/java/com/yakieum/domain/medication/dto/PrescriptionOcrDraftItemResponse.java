package com.yakieum.domain.medication.dto;

import com.yakieum.domain.medication.entity.DosageUnit;
import com.yakieum.domain.schedule.entity.TimeSlot;
import java.math.BigDecimal;
import java.util.List;

/**
 * 처방전·약봉투 OCR 초안의 개별 약품 항목(추출 용법·신뢰도 및 식약처 매칭 결과)을 담는 응답 DTO이다 (API_SPEC.md 14.4절).
 */
public record PrescriptionOcrDraftItemResponse(
		String rawMedicationName,
		BigDecimal dosageAmount,
		DosageUnit dosageUnit,
		Integer dailyDoseCount,
		Integer durationDays,
		List<TimeSlot> suggestedTimeSlots,
		Double confidence,
		OcrMatchedDrugResponse matchedDrug
) {
}
