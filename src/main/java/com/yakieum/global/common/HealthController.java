package com.yakieum.global.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 인증 없이 서버 생존 여부를 확인할 수 있는 경량 헬스체크 API를 제공한다.
 * Actuator 프로브({@code /actuator/health/*})와 별개로 표준 {@link ApiResponse} 포맷이 필요한
 * 클라이언트·외부 모니터링 점검에 사용한다.
 */
@RestController
public class HealthController {

	private final String serviceName;

	public HealthController(@Value("${spring.application.name:yakieum-back}") String serviceName) {
		this.serviceName = serviceName;
	}

	/**
	 * 애플리케이션 구동 상태({@code UP})와 서비스 식별 이름을 반환한다.
	 *
	 * @return 헬스체크 상태를 담은 표준 성공 응답
	 */
	@GetMapping("/api/health")
	public ApiResponse<HealthStatus> health() {
		return ApiResponse.ok("OK", new HealthStatus("UP", serviceName));
	}

	/**
	 * 헬스체크 응답의 상태와 서비스명을 표현한다.
	 *
	 * @param status  서버 상태 문자열 (정상 시 {@code UP})
	 * @param service {@code spring.application.name} 기반 서비스 식별명
	 */
	public record HealthStatus(
			String status,
			String service
	) {
	}
}
