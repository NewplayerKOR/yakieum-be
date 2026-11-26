package com.yakieum.domain.intake.dto;

import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import java.time.OffsetDateTime;

/**
 * 가족 전체 오늘 복약 대시보드 내 개별 프로필 복약 현황 요약 DTO (API_SPEC.md 11.1절).
 */
public record DashboardProfileSummaryResponse(
		Long profileId,
		String profileName,
		RelationshipType relationship,
		String profileImageUrl,
		ProfileRole accessRole,
		int totalCount,
		int takenCount,
		int pendingCount,
		int snoozedCount,
		int missedCount,
		int skippedCount,
		double adherenceRate,
		OffsetDateTime nextPendingTime,
		int lowStockMedicationCount
) {
}
