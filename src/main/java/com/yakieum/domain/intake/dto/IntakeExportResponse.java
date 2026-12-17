package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 복약 이력 JSON 백업 내보내기 응답 DTO이다 (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
 *
 * <p>{@code items}는 {@code date} → 예정/실제 복용 시각 → 유형({@code REGULAR} 우선) 오름차순으로 정렬되며,
 * {@code includePrn}이 {@code true}이면 지정 기간의 PRN 복용 이력이 함께 포함된다.
 */
public record IntakeExportResponse(
		Long profileId,
		LocalDate startDate,
		LocalDate endDate,
		boolean includePrn,
		int totalCount,
		List<IntakeExportItemResponse> items
) {
}
