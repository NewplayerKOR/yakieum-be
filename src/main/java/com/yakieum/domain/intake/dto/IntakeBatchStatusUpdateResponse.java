package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeStatus;
import java.util.List;

/**
 * 다건 복약 상태 일괄 변경 응답 DTO (API_SPEC.md 9.2-1절).
 */
public record IntakeBatchStatusUpdateResponse(
		IntakeStatus targetStatus,
		int updatedCount,
		int skippedCount,
		List<IntakeBatchStatusItemResponse> items
) {
}
