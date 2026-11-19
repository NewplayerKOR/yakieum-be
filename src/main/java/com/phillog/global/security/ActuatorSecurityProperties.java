package com.phillog.global.security;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Spring Boot Actuator 관측 엔드포인트(/actuator/metrics, /actuator/prometheus 등)의 내부망 접근 허용 CIDR 설정.
 */
@ConfigurationProperties(prefix = "phillog.security.actuator")
public record ActuatorSecurityProperties(
		String allowedCidrs
) {

	public static final List<String> DEFAULT_ALLOWED_CIDRS = List.of(
			"127.0.0.1/32",
			"::1/128",
			"10.0.0.0/8",
			"172.16.0.0/12",
			"192.168.0.0/16"
	);

	public List<String> resolvedAllowedCidrs() {
		if (allowedCidrs == null || allowedCidrs.isBlank()) {
			return DEFAULT_ALLOWED_CIDRS;
		}
		List<String> parsed = Arrays.stream(allowedCidrs.split(","))
				.map(String::trim)
				.filter(s -> !s.isBlank())
				.toList();
		return parsed.isEmpty() ? DEFAULT_ALLOWED_CIDRS : parsed;
	}
}
