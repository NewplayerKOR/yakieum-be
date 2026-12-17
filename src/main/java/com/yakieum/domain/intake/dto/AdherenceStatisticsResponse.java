package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 지정 기간의 전체 및 약물별 복약 순응도 통계 리포트 응답 DTO이다 (API_SPEC.md 9.5절).
 *
 * <p>{@code overallAdherenceRate}는 {@code totalScheduledCount} 대비 {@code takenCount} 비율(%)을
 * 소수 첫째 자리까지 반올림한 값이며, 예정 건수가 0이면 {@code 0.0}이다.
 * 진행 중 상태({@code PENDING}, {@code SNOOZED})는 {@code totalScheduledCount}에만 포함된다.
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
