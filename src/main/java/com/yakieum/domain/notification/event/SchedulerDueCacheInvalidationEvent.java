package com.yakieum.domain.notification.event;

/**
 * 도메인 트랜잭션 커밋 이후({@code AFTER_COMMIT}) 서버리스 스케줄러 Smart Gate 캐시를 무효화하기 위한 도메인 이벤트이다.
 *
 * <p>스케줄 변경, 복약 상태 전이, 프로필 유예 시간 수정, 일일 복약 기록 선생성 등
 * 다음 도래 시각을 바꿀 수 있는 쓰기 작업에서 발행한다.
 *
 * @param reason 캐시 무효화를 유발한 도메인 작업 식별 사유(디버그 로그 추적용)
 */
public record SchedulerDueCacheInvalidationEvent(String reason) {

	/**
	 * 추적 사유를 담은 Smart Gate 캐시 무효화 이벤트를 생성한다.
	 */
	public static SchedulerDueCacheInvalidationEvent of(String reason) {
		return new SchedulerDueCacheInvalidationEvent(reason);
	}
}
