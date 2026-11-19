package com.phillog.global.config;

import com.phillog.domain.drug.client.MfdsDurProperties;
import com.phillog.domain.drug.client.MfdsEasyDrugProperties;
import com.phillog.domain.drug.client.MfdsPermitProperties;
import com.phillog.global.security.ActuatorSecurityProperties;
import com.phillog.global.security.CorsProperties;
import com.phillog.global.security.JwtAccessDeniedHandler;
import com.phillog.global.security.JwtAuthenticationEntryPoint;
import com.phillog.global.security.JwtAuthenticationFilter;
import com.phillog.global.security.JwtProperties;
import com.phillog.global.security.OAuth2Properties;
import com.phillog.global.security.RateLimitFilter;
import com.phillog.global.security.RateLimitProperties;
import com.phillog.global.security.TokenRevocationProperties;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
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
		MfdsDurProperties.class
})
@RequiredArgsConstructor
public class SecurityConfig {

	private static final List<String> ALLOWED_CORS_METHODS =
			List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
	private static final List<String> ALLOWED_CORS_HEADERS =
			List.of("Authorization", "Content-Type", "X-Requested-With", "Accept", "Origin");
	private static final List<String> EXPOSED_CORS_HEADERS =
			List.of("Set-Cookie", "Retry-After", "X-RateLimit-Limit", "X-RateLimit-Remaining");

	private final JwtAuthenticationFilter jwtAuthenticationFilter;
	private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
	private final JwtAccessDeniedHandler jwtAccessDeniedHandler;
	private final ObjectProvider<RateLimitFilter> rateLimitFilterProvider;

	@Bean
	public SecurityFilterChain securityFilterChain(
			HttpSecurity http,
			ObjectProvider<ActuatorSecurityProperties> actuatorSecurityPropertiesProvider
	) throws Exception {
		ActuatorSecurityProperties actuatorSecurityProperties = actuatorSecurityPropertiesProvider
				.getIfAvailable(() -> new ActuatorSecurityProperties(null));
		AuthorizationManager<RequestAuthorizationContext> internalNetworkOnly =
				internalNetworkAuthorizationManager(actuatorSecurityProperties.resolvedAllowedCidrs());

		http
				.cors(Customizer.withDefaults())
				.csrf(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.exceptionHandling(exception -> exception
						.authenticationEntryPoint(jwtAuthenticationEntryPoint)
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
						.requestMatchers(
								HttpMethod.POST,
								"/api/v1/auth/signup",
								"/api/v1/auth/login",
								"/api/v1/auth/refresh",
								"/api/v1/auth/oauth2/*"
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
