package com.yakieum.global.config;

import com.yakieum.domain.drug.client.MfdsDurProperties;
import com.yakieum.domain.drug.client.MfdsEasyDrugProperties;
import com.yakieum.domain.drug.client.MfdsPermitProperties;
import com.yakieum.domain.medication.config.PrescriptionOcrProperties;
import com.yakieum.domain.notification.config.SchedulingTriggerProperties;
import com.yakieum.domain.user.config.PasswordResetProperties;
import com.yakieum.domain.user.config.SignupEmailVerificationProperties;
import com.yakieum.global.security.ActuatorSecurityProperties;
import com.yakieum.global.security.CorsProperties;
import com.yakieum.global.security.JwtAccessDeniedHandler;
import com.yakieum.global.security.JwtAuthenticationEntryPoint;
import com.yakieum.global.security.JwtAuthenticationFilter;
import com.yakieum.global.security.JwtProperties;
import com.yakieum.global.security.OAuth2Properties;
import com.yakieum.global.security.RateLimitFilter;
import com.yakieum.global.security.RateLimitProperties;
import com.yakieum.global.security.TokenRevocationProperties;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless JWT 기반 Spring Security 7 필터 체인, 환경변수 기반 CORS,
 * Rate Limit 필터 연계 및 비밀번호 암호화 빈을 구성한다.
 * HTTP 요청 파이프라인의 최전선에서 {@link JwtAuthenticationFilter}, {@link RateLimitFilter},
 * {@link JwtAuthenticationEntryPoint}, {@link JwtAccessDeniedHandler}를 조합한다.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties({
		JwtProperties.class,
		OAuth2Properties.class,
		CorsProperties.class,
		TokenRevocationProperties.class,
		RateLimitProperties.class,
		ActuatorSecurityProperties.class,
		MfdsEasyDrugProperties.class,
		MfdsPermitProperties.class,
		MfdsDurProperties.class,
		PasswordResetProperties.class,
		SignupEmailVerificationProperties.class,
		PrescriptionOcrProperties.class,
		SchedulingTriggerProperties.class
})
@RequiredArgsConstructor
public class SecurityConfig {

	public static final String HEADER_SCHEDULER_SECRET = "X-Scheduler-Secret";
	private static final String SCHEDULER_PATH_ROOT = "/api/internal/scheduler";
	private static final String SCHEDULER_PATH_PREFIX = "/api/internal/scheduler/";

	private static final List<String> ALLOWED_CORS_METHODS =
			List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
	private static final List<String> ALLOWED_CORS_HEADERS =
			List.of("Authorization", "Content-Type", "X-Requested-With", "Accept", "Origin");
	private static final List<String> EXPOSED_CORS_HEADERS = List.of(
			"Set-Cookie",
			"Retry-After",
			"Content-Disposition",
			"X-RateLimit-Limit",
			"X-RateLimit-Remaining"
	);

	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
	private final JwtAccessDeniedHandler jwtAccessDeniedHandler;
	// @WebMvcTest 등 슬라이스 테스트에서 Redis/RateLimitFilter 빈이 없어도 필터 체인을 구성하기 위해 ObjectProvider로 지연 조회한다.
	private final ObjectProvider<RateLimitFilter> rateLimitFilterProvider;

	/**
	 * 애플리케이션 전역 HTTP 보안 필터 체인을 구성한다.
	 *
	 * <p>Stateless 세션, 경로별 공개·인증·내부망 CIDR·스케줄러 시크릿 인가 정책과
	 * {@link JwtAuthenticationFilter} → {@link RateLimitFilter} 순서의 커스텀 필터를 등록한다.
	 *
	 * @param http                                Spring Security HTTP 보안 빌더
	 * @param actuatorSecurityPropertiesProvider  Actuator 내부망 허용 CIDR 프로퍼티 지연 공급자
	 * @param schedulingTriggerPropertiesProvider 내부 스케줄러 시크릿 프로퍼티 지연 공급자
	 * @return 구성된 {@link SecurityFilterChain}
	 * @throws Exception Spring Security 필터 체인 구성 중 오류가 발생한 경우
	 */
	@Bean
	public SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			ObjectProvider<ActuatorSecurityProperties> actuatorSecurityPropertiesProvider,
			ObjectProvider<SchedulingTriggerProperties> schedulingTriggerPropertiesProvider
	) throws Exception {
		// 슬라이스 테스트 등 프로퍼티 빈 미등록 환경에서도 기본 정책(내부망 기본 CIDR / 스케줄러 차단)으로 안전하게 동작시킨다.
		ActuatorSecurityProperties actuatorSecurityProperties = actuatorSecurityPropertiesProvider
				.getIfAvailable(() -> new ActuatorSecurityProperties(null));
		AuthorizationManager<RequestAuthorizationContext> internalNetworkOnly =
				internalNetworkAuthorizationManager(actuatorSecurityProperties.resolvedAllowedCidrs());

		SchedulingTriggerProperties schedulingTriggerProperties = schedulingTriggerPropertiesProvider
				.getIfAvailable(() -> new SchedulingTriggerProperties(null, null));
		AuthorizationManager<RequestAuthorizationContext> schedulerSecretOnly =
				schedulerSecretAuthorizationManager(schedulingTriggerProperties);

		// 1단계: Stateless REST API 기본 설정(CORS 활성화, 세션·CSRF·폼 로그인·HTTP Basic 비활성화)
		http
				.cors(Customizer.withDefaults())
				.csrf(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				// 2단계: 필터 계층 인증(401)·인가(403) 예외를 표준 ApiResponse JSON으로 변환한다.
				.exceptionHandling(exception -> exception
						.authenticationEntryPoint((request, response, authException) -> {
							// 내부 스케줄러 경로는 JWT 인증이 아니라 시크릿 헤더 인가 실패이므로 일관되게 403 응답을 반환한다.
							if (isSchedulerPath(request)) {
								jwtAccessDeniedHandler.handle(
										request,
										response,
										new AccessDeniedException("내부 스케줄러 접근 권한이 없습니다.")
								);
								return;
							}
							jwtAuthenticationEntryPoint.commence(request, response, authException);
						})
						.accessDeniedHandler(jwtAccessDeniedHandler)
				)
				// 3단계: 경로별 공개·내부망·스케줄러 시크릿·JWT 인증 접근 제어 정책
				.authorizeHttpRequests(auth -> auth
						// 브라우저 CORS 프리플라이트 요청은 인증 헤더가 없으므로 전역 허용한다.
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						// 경량 헬스체크 및 Cloud Run liveness/readiness 프로브는 공개한다(prod는 show-details=never로 상세 비노출).
						.requestMatchers(HttpMethod.GET, "/api/health").permitAll()
						.requestMatchers(
								HttpMethod.GET,
								"/actuator/health",
								"/actuator/health/liveness",
								"/actuator/health/readiness"
						).permitAll()
						// Prometheus·JVM 메트릭 등 나머지 Actuator 경로는 외부 노출 방지를 위해 내부망 CIDR만 허용한다.
						.requestMatchers("/actuator/**").access(internalNetworkOnly)
						// GCP Cloud Scheduler 트리거 경로는 공유 시크릿 헤더 검증 통과 요청만 허용한다.
						.requestMatchers("/api/internal/scheduler/**").access(schedulerSecretOnly)
						// 회원가입·이메일 인증·로그인·토큰 재발급·소셜 로그인·비밀번호 재설정 공개 API
						.requestMatchers(
								HttpMethod.POST,
								"/api/v1/auth/signup",
								"/api/v1/auth/signup/email-verification/request",
								"/api/v1/auth/signup/email-verification/confirm",
								"/api/v1/auth/login",
								"/api/v1/auth/refresh",
								"/api/v1/auth/oauth2/*",
								"/api/v1/auth/password-reset/request",
								"/api/v1/auth/password-reset/confirm"
						).permitAll()
						.anyRequest().authenticated()
				)
				// 4단계: JwtAuthenticationFilter를 UsernamePasswordAuthenticationFilter 앞에 배치해 Bearer JWT를 먼저 검증한다.
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

		// RateLimitFilter는 JwtAuthenticationFilter 뒤에 배치해 인증 API(의약품 검색·테스트 알림·프로필 이미지 업로드)가
		// SecurityContext의 회원 ID 기준으로 Rate Limit을 적용할 수 있게 한다.
		RateLimitFilter rateLimitFilter = rateLimitFilterProvider.getIfAvailable();
		if (rateLimitFilter != null) {
			http.addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class);
		}

		return http.build();
	}

	/**
	 * 요청 출발지 IP({@code remoteAddr})가 허용된 내부망 CIDR 목록에 속하는지 검사하는 인가 매니저를 생성한다.
	 */
	private AuthorizationManager<RequestAuthorizationContext> internalNetworkAuthorizationManager(
			List<String> allowedCidrs
	) {
		List<IpAddressMatcher> matchers = allowedCidrs.stream()
				.map(IpAddressMatcher::new)
				.toList();
		return (authentication, context) -> {
			String remoteAddr = context.getRequest().getRemoteAddr();
			boolean allowed = remoteAddr != null && matchers.stream().anyMatch(matcher -> matcher.matches(remoteAddr));
			return new AuthorizationDecision(allowed);
		};
	}

	/**
	 * {@value #HEADER_SCHEDULER_SECRET} 헤더와 서버 설정 시크릿을 상수 시간 비교로 검증하는 인가 매니저를 생성한다.
	 * 시크릿이 미설정된 경우 보안을 우선해 모든 요청을 거부(Fail-Closed)한다.
	 */
	private AuthorizationManager<RequestAuthorizationContext> schedulerSecretAuthorizationManager(
			SchedulingTriggerProperties properties
	) {
		return (authentication, context) -> {
			if (properties == null || !properties.hasTriggerSecret()) {
				return new AuthorizationDecision(false);
			}
			String provided = context.getRequest().getHeader(HEADER_SCHEDULER_SECRET);
			if (provided == null || provided.isBlank()) {
				return new AuthorizationDecision(false);
			}
			byte[] expectedBytes = properties.triggerSecret().trim().getBytes(StandardCharsets.UTF_8);
			byte[] providedBytes = provided.trim().getBytes(StandardCharsets.UTF_8);
			// 문자열 equals 대신 상수 시간 비교를 사용해 타이밍 공격으로 시크릿을 추론하는 시도를 차단한다.
			boolean matched = expectedBytes.length > 0 && MessageDigest.isEqual(expectedBytes, providedBytes);
			return new AuthorizationDecision(matched);
		};
	}

	private boolean isSchedulerPath(HttpServletRequest request) {
		if (request == null) {
			return false;
		}
		String uri = request.getRequestURI();
		return uri != null && (SCHEDULER_PATH_ROOT.equals(uri) || uri.startsWith(SCHEDULER_PATH_PREFIX));
	}

	/**
	 * 환경변수 기반 허용 출처와 자격 증명 전송을 지원하는 전역 CORS 정책을 구성한다.
	 * 브라우저가 {@code HttpOnly} {@code refresh_token} 쿠키를 전송하고 Rate Limit·파일 다운로드 헤더를
	 * 읽을 수 있도록 {@code allowCredentials=true}와 {@link #EXPOSED_CORS_HEADERS}를 함께 설정한다.
	 *
	 * @param corsProperties 허용 출처 및 프리플라이트 캐시 시간 프로퍼티
	 * @return 전체 경로({@code /**})에 적용할 {@link CorsConfigurationSource}
	 */
	@Bean
	public CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
		CorsConfiguration configuration = new CorsConfiguration();
		configuration.setAllowedOrigins(corsProperties.resolvedAllowedOrigins());
		configuration.setAllowedMethods(ALLOWED_CORS_METHODS);
		configuration.setAllowedHeaders(ALLOWED_CORS_HEADERS);
		configuration.setExposedHeaders(EXPOSED_CORS_HEADERS);
		configuration.setAllowCredentials(true);
		configuration.setMaxAge(corsProperties.resolvedMaxAgeSeconds());

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", configuration);
		return source;
	}

	/**
	 * 회원 비밀번호 단방향 해싱과 검증에 사용할 BCrypt 기반 {@link PasswordEncoder}를 등록한다.
	 *
	 * @return 솔트가 자동 적용되는 {@link BCryptPasswordEncoder} 인스턴스
	 */
	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}
}
