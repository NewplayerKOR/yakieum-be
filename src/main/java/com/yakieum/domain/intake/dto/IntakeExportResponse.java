package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 복약 이력 JSON 백업 내보내기 응답 DTO (SRS.md 5.13절 F12, API_SPEC.md 13.3절).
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
