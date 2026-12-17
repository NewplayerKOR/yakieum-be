package com.yakieum.domain.symptom.dto;

import com.yakieum.domain.symptom.entity.SymptomSeverity;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 복약 이상반응·증상 메모 등록 요청 DTO이다 (API_SPEC.md 12.6절).
 *
 * <p>{@code medicationId}와 {@code intakeLogId}는 선택 연결 대상이며, 전달 시 요청 프로필 소속 여부를 교차 검증한다.
 * {@code occurredAt}을 생략({@code null})하면 프로필 소유자 타임존 기준 현재 시각으로 자동 기록한다.
 * {@code symptoms}는 공백·중복 태그를 제거해 정규화하며 최대 10개(각 50자 이하)까지 허용한다.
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
