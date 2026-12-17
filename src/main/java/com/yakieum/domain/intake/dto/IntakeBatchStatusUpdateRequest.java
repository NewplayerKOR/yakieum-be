package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeStatus;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 다건 복약 상태 일괄 변경(1~30건) 요청 DTO이다 (API_SPEC.md 9.2-1절).
 *
 * <p>{@code status}는 {@code TAKEN}, {@code SKIPPED}, {@code PENDING}(롤백)만 허용하며
 * {@code SNOOZED}·{@code MISSED}로의 직접 변경은 서비스에서 거부한다.
 * {@code actualTakenAt}은 {@code TAKEN} 전이 시에만 적용되며 생략({@code null})하면 서버 현재 시각을 기록한다.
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
