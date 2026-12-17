package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.profile.entity.Profile;
import java.time.LocalDate;
import java.util.List;

/**
 * 특정 일자의 프로필별 복약 체크리스트와 상태별 요약 카운트를 담는 응답 DTO이다 (API_SPEC.md 9.1절).
 */
public record DailyIntakeChecklistResponse(
		Long profileId,
		String profileName,
		LocalDate date,
		DailyIntakeSummaryResponse summary,
		List<IntakeLogItemResponse> logs
) {

	/**
	 * 프로필, 기준 일자, 복약 기록 목록으로부터 상태별 요약 카운트와 개별 항목 목록을 조합해 응답 DTO를 생성한다.
	 */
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
