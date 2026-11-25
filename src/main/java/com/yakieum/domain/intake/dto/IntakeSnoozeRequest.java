package com.yakieum.domain.intake.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 다시 알림(Snooze) 요청 DTO (API_SPEC.md 9.3절).
 */
public record IntakeSnoozeRequest(
		@NotNull(message = "다시 알림 시간(분)은 필수입니다.")
		Integer snoozeMinutes
) {
}
