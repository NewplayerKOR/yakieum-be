package com.yakieum.domain.notification.dto;

/**
 * 내부 스케줄러 1분 트리거(POST /api/internal/scheduler/tick) 응답 DTO (API_SPEC.md 15.1절).
 */
public record SchedulerTickResponse(
		boolean skipped,
		boolean lockAcquired,
		int remindersSent,
		int missedCount,
		Long nextDueEpochSec
) {
}
