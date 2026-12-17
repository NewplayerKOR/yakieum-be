package com.yakieum.domain.symptom.dto;

import com.yakieum.domain.symptom.entity.SymptomSeverity;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 복약 이상반응·증상 메모 부분 수정(PATCH) 요청 DTO이다 (API_SPEC.md 12.8절).
 *
 * <p>전달된 non-null 필드만 기존 기록에 반영하며, {@code null} 필드는 기존 값을 유지한다.
 * 단, {@code memo}에 빈 문자열 또는 공백만 전달하면 기존 메모를 {@code null}로 초기화한다.
 * {@code medicationId}나 {@code intakeLogId}를 변경할 때는 동일 프로필 소속 여부를 교차 검증한다.
 */
public record SymptomLogUpdateRequest(
		Long medicationId,

		Long intakeLogId,

		OffsetDateTime occurredAt,

		SymptomSeverity severity,

		@Size(max = 10, message = "증상 태그는 최대 10개까지 입력할 수 있습니다.")
		List<@Size(max = 50, message = "각 증상 태그는 50자 이하여야 합니다.") String> symptoms,

		@Size(max = 1000, message = "증상 메모는 1000자 이하여야 합니다.")
		String memo
) {
}
