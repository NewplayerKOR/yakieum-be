package com.yakieum.domain.notification.dto;

/**
 * 내부 스케줄러 일일 유지보수 트리거(POST /api/internal/scheduler/daily-maintenance) 응답 DTO (API_SPEC.md 15.2절).
 */
public record DailyMaintenanceResponse(
		int materializedCount,
		int cleanedNotificationCount
) {
}
