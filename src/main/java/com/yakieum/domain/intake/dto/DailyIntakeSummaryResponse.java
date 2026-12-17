package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import java.util.List;

/**
 * 일간 복약 체크리스트의 전체 건수 및 5개 복약 상태별 카운트 요약 DTO이다 (API_SPEC.md 9.1절).
 */
public record DailyIntakeSummaryResponse(
		int totalCount,
		int takenCount,
		int pendingCount,
		int snoozedCount,
		int skippedCount,
		int missedCount
) {

	/**
	 * 복약 기록 목록을 한 번 순회해 상태별({@code TAKEN}, {@code PENDING}, {@code SNOOZED}, {@code SKIPPED}, {@code MISSED}) 건수를 집계한다.
	 */
	public static DailyIntakeSummaryResponse from(List<IntakeLog> logs) {
		int taken = 0;
		int pending = 0;
		int snoozed = 0;
		int skipped = 0;
		int missed = 0;

		for (IntakeLog log : logs) {
			switch (log.getStatus()) {
				case TAKEN -> taken++;
				case PENDING -> pending++;
				case SNOOZED -> snoozed++;
				case SKIPPED -> skipped++;
				case MISSED -> missed++;
			}
		}

		return new DailyIntakeSummaryResponse(
				logs.size(),
				taken,
				pending,
				snoozed,
				skipped,
				missed
		);
	}
}
