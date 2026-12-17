package com.yakieum.domain.notification.dto;

/**
 * 내부 스케줄러 약물 소진 임박 알림 트리거({@code POST /api/internal/scheduler/low-stock})의
 * 실행 결과를 담는다 (API_SPEC.md 15.3절).
 *
 * <p>타 인스턴스가 분산 락을 보유 중이면 배치를 건너뛰고 {@code lockAcquired=false}, {@code alertCount=0}으로 응답한다.
 */
public record LowStockTriggerResponse(
		boolean lockAcquired,
		int alertCount
) {
}
