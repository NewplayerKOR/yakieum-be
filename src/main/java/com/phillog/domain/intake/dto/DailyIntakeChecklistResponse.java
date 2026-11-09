package com.phillog.domain.intake.dto;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.profile.entity.Profile;
import java.time.LocalDate;
import java.util.List;

/**
 * 일자별 복약 체크리스트 조회 응답 DTO (API_SPEC.md 9.1절).
 */
public record DailyIntakeChecklistResponse(
		Long profileId,
		String profileName,
		LocalDate date,
		DailyIntakeSummaryResponse summary,
		List<IntakeLogItemResponse> logs
) {

	public static DailyIntakeChecklistResponse of(
			Profile profile,
			LocalDate date,
			List<IntakeLog> logs
	) {
		List<IntakeLogItemResponse> logItems = logs.stream()
				.map(IntakeLogItemResponse::from)
				.toList();
		return new DailyIntakeChecklistResponse(
				profile.getId(),
				profile.getName(),
				date,
				DailyIntakeSummaryResponse.from(logs),
				logItems
		);
	}
}
