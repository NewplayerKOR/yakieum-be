package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 기간별 복약 순응도 통계 리포트 응답 DTO (API_SPEC.md 9.5절).
 */
public record AdherenceStatisticsResponse(
		Long profileId,
		LocalDate startDate,
		LocalDate endDate,
		double overallAdherenceRate,
		int totalScheduledCount,
		int takenCount,
		int missedCount,
		int skippedCount,
		List<MedicationAdherenceResponse> byMedication
) {
}
