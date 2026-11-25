package com.yakieum.global.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 시스템 상태 확인을 위한 헬스체크 컨트롤러.
 */
@RestController
public class HealthController {

	private final String serviceName;

	public HealthController(@Value("${spring.application.name:phill-log-back}") String serviceName) {
		this.serviceName = serviceName;
	}

	/**
	 * 서버 구동 상태(UP)와 서비스 이름을 반환한다.
	 */
	@GetMapping("/api/health")
	public ApiResponse<HealthStatus> health() {
		return ApiResponse.ok("OK", new HealthStatus("UP", serviceName));
	}

	/**
	 * 헬스체크 응답 데이터 레코드.
	 */
	public record HealthStatus(
			String status,
			String service
	) {
	}
}
