package com.yakieum.global.security;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Spring Boot Actuator 관측 엔드포인트({@code /actuator/metrics}, {@code /actuator/prometheus} 등)의
 * 내부망 접근 허용 CIDR 목록을 바인딩한다.
 * {@code SecurityConfig}의 내부망 인가 매니저가 이 설정을 참조해 외부 인터넷의 메트릭 수집을 차단한다.
 *
 * @param allowedCidrs 쉼표로 구분된 허용 CIDR 목록 문자열 (미설정 시 루프백 및 RFC 1918 사설망 기본값 적용)
 */
@ConfigurationProperties(prefix = "yakieum.security.actuator")
public record ActuatorSecurityProperties(
		String allowedCidrs
) {

	// 기본 허용 대역: IPv4/IPv6 루프백 및 RFC 1918 사설 네트워크
	public static final List<String> DEFAULT_ALLOWED_CIDRS = List.of(
			"127.0.0.1/32",
			"::1/128",
			"10.0.0.0/8",
			"172.16.0.0/12",
			"192.168.0.0/16"
	);

	/**
	 * 쉼표 구분 문자열을 공백 제거 후 파싱해 유효한 CIDR 목록을 반환한다.
	 * 설정값이 비어 있거나 파싱 결과가 없으면 {@link #DEFAULT_ALLOWED_CIDRS}를 폴백으로 사용한다.
	 *
	 * @return {@code IpAddressMatcher} 생성에 사용할 CIDR 문자열 목록
	 */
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
