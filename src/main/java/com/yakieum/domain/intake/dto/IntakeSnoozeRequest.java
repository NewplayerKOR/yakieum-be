package com.yakieum.domain.intake.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 복약 알림 다시 알림(Snooze) 요청 DTO이다 (API_SPEC.md 9.3절).
 *
 * <p>{@code snoozeMinutes}는 분 단위 지연 시간이며, 서비스 정책상 {@code 10}분 또는 {@code 30}분만 허용한다.
 */
public record IntakeSnoozeRequest(
		@NotNull(message = "다시 알림 시간(분)은 필수입니다.")
		Integer snoozeMinutes
) {
}
