package com.phillog.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 가족 전체 오늘 복약 대시보드 통합 조회 응답 DTO (API_SPEC.md 11.1절).
 */
public record DashboardTodayResponse(
		LocalDate date,
		int totalProfiles,
		int totalPendingCount,
		int totalMissedCount,
		long unreadNotificationCount,
		List<DashboardProfileSummaryResponse> profiles
) {
}
