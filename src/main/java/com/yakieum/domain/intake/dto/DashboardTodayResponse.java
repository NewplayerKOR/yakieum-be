package com.yakieum.domain.intake.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 가족 전체 오늘 복약 대시보드 통합 조회 응답 DTO이다 (API_SPEC.md 11.1절).
 *
 * <p>{@code totalPendingCount}는 접근 가능한 전체 프로필의 {@code PENDING}과 {@code SNOOZED} 건수를 합산한 값이다.
 * {@code profiles}는 본인 소유({@code SELF}) → 소유 가족 프로필 → 공유받은 프로필 순으로 정렬되어 반환된다.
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
