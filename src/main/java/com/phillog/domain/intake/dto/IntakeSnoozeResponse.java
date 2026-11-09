package com.phillog.domain.intake.dto;

import com.phillog.domain.intake.entity.IntakeLog;
import com.phillog.domain.intake.entity.IntakeStatus;
import java.time.OffsetDateTime;

/**
 * 다시 알림(Snooze) 설정 응답 DTO (API_SPEC.md 9.3절).
 */
public record IntakeSnoozeResponse(
		Long logId,
		IntakeStatus status,
		int snoozeCount,
		int maxSnoozeCount,
		OffsetDateTime nextSnoozeAt
) {

	public static IntakeSnoozeResponse of(IntakeLog log, int maxSnoozeCount) {
		return new IntakeSnoozeResponse(
				log.getId(),
				log.getStatus(),
				log.getSnoozeCount(),
				maxSnoozeCount,
				log.getNextSnoozeAt()
		);
	}
}
