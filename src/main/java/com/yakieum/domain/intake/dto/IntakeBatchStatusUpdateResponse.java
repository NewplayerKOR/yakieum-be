package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeStatus;
import java.util.List;

/**
 * 다건 복약 상태 일괄 변경 결과 응답 DTO이다 (API_SPEC.md 9.2-1절).
 *
 * <p>{@code updatedCount}는 실제로 상태가 전이된 건수이며, {@code skippedCount}는 이미 목표 상태여서
 * 멱등 건너뜀 처리된 건수이다. {@code items}는 중복 제거된 요청 {@code logIds} 순서를 유지한다.
 */
public record IntakeBatchStatusUpdateResponse(
		IntakeStatus targetStatus,
		int updatedCount,
		int skippedCount,
		List<IntakeBatchStatusItemResponse> items
) {
}
