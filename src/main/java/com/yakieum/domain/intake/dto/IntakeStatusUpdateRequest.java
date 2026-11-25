package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * 복약 상태 체크(TAKEN, SKIPPED) 및 취소 롤백(PENDING) 요청 DTO (API_SPEC.md 9.2절).
 */
public record IntakeStatusUpdateRequest(
		@NotNull(message = "변경할 복약 상태는 필수입니다.")
		IntakeStatus status,

		OffsetDateTime actualTakenAt,

		@Size(max = 500, message = "복용 메모는 500자 이하여야 합니다.")
		String note
) {
}
