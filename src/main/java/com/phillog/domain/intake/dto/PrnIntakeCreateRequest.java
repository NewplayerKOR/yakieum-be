package com.phillog.domain.intake.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * 필요시 복용(PRN) 기록 생성 요청 DTO (API_SPEC.md 12.1절).
 */
public record PrnIntakeCreateRequest(
		@NotNull(message = "대상 약물 ID는 필수입니다.")
		Long medicationId,

		@DecimalMin(value = "0.01", message = "복용량은 0보다 커야 합니다.")
		BigDecimal dosageAmount,

		OffsetDateTime takenAt,

		@Size(max = 500, message = "복용 메모는 500자 이하여야 합니다.")
		String note,

		Boolean force
) {
}
