package com.phillog.domain.schedule.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 복수 시간대·다건 복약 스케줄 일괄 등록 요청 DTO (API_SPEC.md 8.3절).
 */
public record IntakeScheduleBatchCreateRequest(
		@NotEmpty(message = "일괄 등록할 스케줄 목록은 최소 1건 이상이어야 합니다.")
		@Size(min = 1, max = 30, message = "복약 스케줄은 한 번에 최대 30건까지 일괄 등록할 수 있습니다.")
		@Valid
		List<@NotNull(message = "스케줄 항목은 null일 수 없습니다.") IntakeScheduleCreateRequest> schedules
) {
}
