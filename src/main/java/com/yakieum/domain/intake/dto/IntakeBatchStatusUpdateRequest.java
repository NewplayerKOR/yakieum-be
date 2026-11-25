package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeStatus;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 다건 복약 상태 일괄 변경 요청 DTO (API_SPEC.md 9.2-1절).
 */
public record IntakeBatchStatusUpdateRequest(
		@NotEmpty(message = "복약 기록 ID 목록은 최소 1건 이상이어야 합니다.")
		@Size(min = 1, max = 30, message = "일괄 복약 상태 변경은 1건 이상 30건 이하만 가능합니다.")
		List<@NotNull(message = "복약 기록 ID는 null일 수 없습니다.") Long> logIds,

		@NotNull(message = "변경할 복약 상태는 필수입니다.")
		IntakeStatus status,

		OffsetDateTime actualTakenAt,

		@Size(max = 500, message = "복용 메모는 500자 이하여야 합니다.")
		String note
) {
}
