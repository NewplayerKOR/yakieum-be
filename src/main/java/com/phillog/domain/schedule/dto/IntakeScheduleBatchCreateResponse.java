package com.phillog.domain.schedule.dto;

import java.util.List;

/**
 * 복수 시간대·다건 복약 스케줄 일괄 등록 응답 DTO (API_SPEC.md 8.3절).
 */
public record IntakeScheduleBatchCreateResponse(
		int createdCount,
		List<IntakeScheduleResponse> schedules
) {
	public static IntakeScheduleBatchCreateResponse of(List<IntakeScheduleResponse> schedules) {
		List<IntakeScheduleResponse> safeSchedules = schedules != null ? List.copyOf(schedules) : List.of();
		return new IntakeScheduleBatchCreateResponse(safeSchedules.size(), safeSchedules);
	}
}
