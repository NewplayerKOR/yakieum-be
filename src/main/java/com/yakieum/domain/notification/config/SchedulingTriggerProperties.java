package com.yakieum.domain.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 서버리스 알림 스케줄러 HTTP 트리거 인증과 Upstash Redis Smart Gate 설정({@code yakieum.scheduling.*})을 바인딩한다.
 * {@code SecurityConfig}의 {@code X-Scheduler-Secret} 상수 시간 검증과
 * {@code SchedulerDueCacheService}의 유휴 조회 건너뜀 제어에 함께 사용한다.
 *
 * @param triggerSecret   GCP Cloud Scheduler 요청의 {@code X-Scheduler-Secret} 헤더와 비교할 공유 시크릿
 *                        (미설정 시 보안을 우선해 Fail-Closed로 모든 트리거 요청을 차단한다)
 * @param dueCacheEnabled Upstash Redis Smart Gate 유휴 건너뜀 캐시 활성화 여부({@code null}이면 {@code true}로 동작한다)
 */
@ConfigurationProperties(prefix = "yakieum.scheduling")
public record SchedulingTriggerProperties(
		String triggerSecret,
		Boolean dueCacheEnabled
) {

	/**
	 * 내부 스케줄러 트리거 시크릿이 공백이 아닌 유효 문자열로 설정되었는지 반환한다.
	 * {@code SecurityConfig}가 시크릿 미설정 상태에서 요청을 Fail-Closed로 거부할지 판별할 때 사용한다.
	 *
	 * @return 유효한 트리거 시크릿 설정 여부
	 */
	public boolean hasTriggerSecret() {
		return triggerSecret != null && !triggerSecret.isBlank();
	}

	/**
	 * Redis Smart Gate 유휴 건너뜀 캐시의 활성화 여부를 반환한다.
	 * 프로퍼티가 생략({@code null})되어도 Neon DB 자동 절전 보호를 유지하기 위해 기본값 {@code true}로 해석한다.
	 *
	 * @return Smart Gate 유휴 건너뜀 캐시 활성화 여부
	 */
	public boolean isDueCacheEnabled() {
		return dueCacheEnabled == null || dueCacheEnabled;
	}
}
