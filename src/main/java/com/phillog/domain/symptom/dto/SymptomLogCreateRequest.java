package com.phillog.domain.symptom.dto;

import com.phillog.domain.symptom.entity.SymptomSeverity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 복약 이상반응·증상 메모 등록 요청 DTO (API_SPEC.md 12.6절).
 */
public record SymptomLogCreateRequest(
		Long medicationId,

		Long intakeLogId,

		OffsetDateTime occurredAt,

		@NotNull(message = "증상 심각도는 필수입니다.")
		SymptomSeverity severity,

		@Size(max = 10, message = "증상 태그는 최대 10개까지 입력할 수 있습니다.")
		List<@Size(max = 50, message = "각 증상 태그는 50자 이하여야 합니다.") String> symptoms,

		@Size(max = 1000, message = "증상 메모는 1000자 이하여야 합니다.")
		String memo
) {
}
