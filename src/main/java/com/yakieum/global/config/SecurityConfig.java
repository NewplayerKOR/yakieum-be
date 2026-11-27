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
 * Stateless JWT 기반 Spring Security 7 필터 체인, 환경변수 기반 CORS, Rate Limiting 및 비밀번호 암호화 설정.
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
	private final ObjectProvider<RateLimitFilter> rateLimitFilterProvider;

	@Bean
	public SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			ObjectProvider<ActuatorSecurityProperties> actuatorSecurityPropertiesProvider,
			ObjectProvider<SchedulingTriggerProperties> schedulingTriggerPropertiesProvider
	) throws Exception {
		ActuatorSecurityProperties actuatorSecurityProperties = actuatorSecurityPropertiesProvider
				.getIfAvailable(() -> new ActuatorSecurityProperties(null));
		AuthorizationManager<RequestAuthorizationContext> internalNetworkOnly =
				internalNetworkAuthorizationManager(actuatorSecurityProperties.resolvedAllowedCidrs());

		SchedulingTriggerProperties schedulingTriggerProperties = schedulingTriggerPropertiesProvider
				.getIfAvailable(() -> new SchedulingTriggerProperties(null, null));
		AuthorizationManager<RequestAuthorizationContext> schedulerSecretOnly =
				schedulerSecretAuthorizationManager(schedulingTriggerProperties);

		http
				.cors(Customizer.withDefaults())
				.csrf(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(exception -> exception
						.authenticationEntryPoint((request, response, authException) -> {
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
				.authorizeHttpRequests(auth -> auth
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/health").permitAll()
						.requestMatchers(
								HttpMethod.GET,
								"/actuator/health",
								"/actuator/health/liveness",
								"/actuator/health/readiness"
						).permitAll()
						.requestMatchers("/actuator/**").access(internalNetworkOnly)
						.requestMatchers("/api/internal/scheduler/**").access(schedulerSecretOnly)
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
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

		RateLimitFilter rateLimitFilter = rateLimitFilterProvider.getIfAvailable();
		if (rateLimitFilter != null) {
			http.addFilterAfter(rateLimitFilter, JwtAuthenticationFilter.class);
		}

		return http.build();
	}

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

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}
}
