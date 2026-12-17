package com.yakieum.domain.notification.dto;

/**
 * 내부 스케줄러 일일 유지보수 트리거({@code POST /api/internal/scheduler/daily-maintenance})의
 * 실행 결과를 담는다 (API_SPEC.md 15.2절).
 *
 * <p>당일 선생성된 복약 기록 건수({@code materializedCount})와 30일 보관 주기 경과로 정리된
 * 인앱 알림 이력 건수({@code cleanedNotificationCount})를 반환한다.
 */
public record DailyMaintenanceResponse(
		int materializedCount,
		int cleanedNotificationCount
) {
}
