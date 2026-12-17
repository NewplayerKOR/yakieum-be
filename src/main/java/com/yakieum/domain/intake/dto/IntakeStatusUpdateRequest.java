package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

/**
 * 단건 복약 상태 변경({@code TAKEN}, {@code SKIPPED}) 및 취소 롤백({@code PENDING}) 요청 DTO이다 (API_SPEC.md 9.2절).
 *
 * <p>{@code SNOOZED}·{@code MISSED}로의 직접 변경과 동일 상태로의 재전이는 서비스에서 거부한다.
 * {@code actualTakenAt}은 {@code TAKEN} 전이 시에만 사용하며 생략({@code null})하면 서버 현재 시각을 기록한다.
 */
public record IntakeStatusUpdateRequest(
		@NotNull(message = "변경할 복약 상태는 필수입니다.")
		IntakeStatus status,

		OffsetDateTime actualTakenAt,

		@Size(max = 500, message = "복용 메모는 500자 이하여야 합니다.")
		String note
) {
}
