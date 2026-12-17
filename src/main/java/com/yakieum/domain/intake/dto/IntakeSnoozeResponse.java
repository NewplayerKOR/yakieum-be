package com.yakieum.domain.intake.dto;

import com.yakieum.domain.intake.entity.IntakeLog;
import com.yakieum.domain.intake.entity.IntakeStatus;
import java.time.OffsetDateTime;

/**
 * 복약 알림 다시 알림(Snooze) 설정 결과 응답 DTO이다 (API_SPEC.md 9.3절).
 *
 * <p>{@code snoozeCount}는 누적 다시 알림 횟수이며, {@code maxSnoozeCount}는 1건당 허용 상한(3회)이다.
 */
public record IntakeSnoozeResponse(
		Long logId,
		IntakeStatus status,
		int snoozeCount,
		int maxSnoozeCount,
		OffsetDateTime nextSnoozeAt
) {

	/**
	 * 다시 알림이 적용된 {@link IntakeLog}와 허용 상한({@code maxSnoozeCount})으로 응답 DTO를 생성한다.
	 */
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
