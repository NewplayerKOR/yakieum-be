package com.yakieum.domain.intake.dto;

import com.yakieum.domain.profile.entity.ProfileRole;
import com.yakieum.domain.profile.entity.RelationshipType;
import java.time.OffsetDateTime;

/**
 * 가족 전체 오늘 복약 대시보드 내 개별 프로필 복약 현황 요약 DTO이다 (API_SPEC.md 11.1절).
 *
 * <p>{@code adherenceRate}는 당일 전체 예정 건수 대비 복용 완료 비율(%)의 소수 첫째 자리 반올림 값이다.
 * {@code nextPendingTime}은 {@code PENDING} 또는 {@code SNOOZED} 상태 기록 중 가장 이른 예정 시각이며,
 * 남은 예정 복약이 없으면 {@code null}이다. {@code lowStockMedicationCount}는 잔여 수량이 3회분 이하인 활성 약물 수이다.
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
