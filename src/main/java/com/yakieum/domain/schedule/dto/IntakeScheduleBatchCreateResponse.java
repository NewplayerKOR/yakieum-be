package com.yakieum.domain.schedule.dto;

import java.util.List;

/**
 * 복수 시간대·다건 복약 스케줄 일괄 등록 응답 DTO이다 (API_SPEC.md 8.3절).
 */
public record IntakeScheduleBatchCreateResponse(
		int createdCount,
		List<IntakeScheduleResponse> schedules
) {
	/**
	 * 생성된 스케줄 응답 목록을 불변 리스트로 감싸 생성 건수와 함께 일괄 응답 DTO를 생성한다.
	 */
	public static IntakeScheduleBatchCreateResponse of(List<IntakeScheduleResponse> schedules) {
		List<IntakeScheduleResponse> safeSchedules = schedules != null ? List.copyOf(schedules) : List.of();
		return new IntakeScheduleBatchCreateResponse(safeSchedules.size(), safeSchedules);
	}
}
