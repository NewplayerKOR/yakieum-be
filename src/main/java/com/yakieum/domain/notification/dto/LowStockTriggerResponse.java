package com.yakieum.domain.notification.dto;

/**
 * 내부 스케줄러 소진 임박 알림 트리거(POST /api/internal/scheduler/low-stock) 응답 DTO (API_SPEC.md 15.3절).
 */
public record LowStockTriggerResponse(
		boolean lockAcquired,
		int alertCount
) {
}
