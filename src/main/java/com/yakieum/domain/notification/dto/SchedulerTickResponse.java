package com.yakieum.domain.notification.dto;

/**
 * 내부 스케줄러 1분 주기 트리거({@code POST /api/internal/scheduler/tick})의 실행 결과를 담는다
 * (API_SPEC.md 15.1절).
 */
public record SchedulerTickResponse(
		// Redis Smart Gate 캐시 히트로 예정 도래 전이라 DB 조회 없이 조기 종료했는지 여부이다.
		boolean skipped,
		// Redis 분산 락을 획득해 배치를 실행했는지 여부이다(Smart Gate 건너뜀 또는 타 인스턴스 락 보유 시 false이다).
		boolean lockAcquired,
		int remindersSent,
		int missedCount,
		// 다음 예정 알림 도래 시각(Unix Epoch Seconds)이며 예정 알림이 없거나 락을 미획득한 경우 null이다.
		Long nextDueEpochSec
) {
}
