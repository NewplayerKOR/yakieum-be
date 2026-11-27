package com.yakieum.global.security;

import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.security.RedisRateLimiter.RateLimitDecision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * 핵심 인증(/api/v1/auth/login, /api/v1/auth/signup, /api/v1/auth/signup/email-verification/*,
 * /api/v1/auth/password-reset/request), 의약품 검색(/api/v1/drugs/search),
 * 테스트 알림(/api/v1/notifications/test) 및 프로필 아바타 업로드(/api/v1/profiles/{profileId}/image) API에
 * IP·계정별 Redis Rate Limiting(429 Too Many Requests)을 적용하는 서블릿 필터.
 */
@Component
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

	public static final String CODE_TOO_MANY_REQUESTS = "COMMON_TOO_MANY_REQUESTS";
	public static final String MESSAGE_TOO_MANY_REQUESTS = "요청 횟수 제한을 초과했습니다. 잠시 후 다시 시도해 주세요.";
	public static final String HEADER_RATE_LIMIT = "X-RateLimit-Limit";
	public static final String HEADER_RATE_LIMIT_REMAINING = "X-RateLimit-Remaining";

	private static final String LOGIN_PATH = "/api/v1/auth/login";
	private static final String SIGNUP_PATH = "/api/v1/auth/signup";
	private static final String EMAIL_VERIFICATION_REQUEST_PATH = "/api/v1/auth/signup/email-verification/request";
	private static final String EMAIL_VERIFICATION_CONFIRM_PATH = "/api/v1/auth/signup/email-verification/confirm";
	private static final String PASSWORD_RESET_REQUEST_PATH = "/api/v1/auth/password-reset/request";
	private static final String DRUG_SEARCH_PATH = "/api/v1/drugs/search";
	private static final String NOTIFICATION_TEST_PATH = "/api/v1/notifications/test";
	private static final Pattern PROFILE_IMAGE_UPLOAD_PATH_PATTERN =
			Pattern.compile("^/api/v1/profiles/[^/]+/image$");

	private final RateLimitProperties rateLimitProperties;
	private final ObjectProvider<RedisRateLimiter> redisRateLimiterProvider;
	private final JsonMapper jsonMapper;

	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		RedisRateLimiter redisRateLimiter = redisRateLimiterProvider.getIfAvailable();
		if (!rateLimitProperties.isEnabled() || redisRateLimiter == null) {
			filterChain.doFilter(request, response);
			return;
		}

		RateLimitRule rule = resolveRule(request);
		if (rule == null) {
			filterChain.doFilter(request, response);
			return;
		}

		RateLimitDecision decision = redisRateLimiter.checkAndConsume(
				rule.key(),
				rule.maxRequests(),
				rule.windowSeconds()
		);

		response.setHeader(HEADER_RATE_LIMIT, String.valueOf(decision.limit()));
		response.setHeader(HEADER_RATE_LIMIT_REMAINING, String.valueOf(decision.remaining()));

		if (!decision.allowed()) {
			response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
			response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(decision.retryAfterSeconds()));
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.setCharacterEncoding(StandardCharsets.UTF_8.name());
			ApiResponse<Void> body = ApiResponse.error(CODE_TOO_MANY_REQUESTS, MESSAGE_TOO_MANY_REQUESTS);
			response.getWriter().write(jsonMapper.writeValueAsString(body));
			return;
		}

		filterChain.doFilter(request, response);
	}

	private RateLimitRule resolveRule(HttpServletRequest request) {
		String method = request.getMethod();
		String path = request.getRequestURI();

		if (HttpMethod.POST.matches(method) && LOGIN_PATH.equals(path)) {
			String clientIp = resolveClientIp(request);
			return new RateLimitRule(
					"rate-limit:auth:login:ip:" + clientIp,
					rateLimitProperties.resolvedLoginMaxRequests(),
					rateLimitProperties.resolvedLoginWindowSeconds()
			);
		}

		if (HttpMethod.POST.matches(method) && SIGNUP_PATH.equals(path)) {
			String clientIp = resolveClientIp(request);
			return new RateLimitRule(
					"rate-limit:auth:signup:ip:" + clientIp,
					rateLimitProperties.resolvedSignupMaxRequests(),
					rateLimitProperties.resolvedSignupWindowSeconds()
			);
		}

		if (HttpMethod.POST.matches(method) && EMAIL_VERIFICATION_REQUEST_PATH.equals(path)) {
			String clientIp = resolveClientIp(request);
			return new RateLimitRule(
					"rate-limit:auth:signup-email-verify:request:ip:" + clientIp,
					rateLimitProperties.resolvedEmailVerificationRequestMaxRequests(),
					rateLimitProperties.resolvedEmailVerificationRequestWindowSeconds()
			);
		}

		if (HttpMethod.POST.matches(method) && EMAIL_VERIFICATION_CONFIRM_PATH.equals(path)) {
			String clientIp = resolveClientIp(request);
			return new RateLimitRule(
					"rate-limit:auth:signup-email-verify:confirm:ip:" + clientIp,
					rateLimitProperties.resolvedEmailVerificationConfirmMaxRequests(),
					rateLimitProperties.resolvedEmailVerificationConfirmWindowSeconds()
			);
		}

		if (HttpMethod.POST.matches(method) && PASSWORD_RESET_REQUEST_PATH.equals(path)) {
			String clientIp = resolveClientIp(request);
			return new RateLimitRule(
					"rate-limit:auth:password-reset:ip:" + clientIp,
					rateLimitProperties.resolvedPasswordResetMaxRequests(),
					rateLimitProperties.resolvedPasswordResetWindowSeconds()
			);
		}

		if (HttpMethod.GET.matches(method) && DRUG_SEARCH_PATH.equals(path)) {
			String subject = resolveAuthenticatedUserOrIp(request);
			return new RateLimitRule(
					"rate-limit:drugs:search:" + subject,
					rateLimitProperties.resolvedDrugSearchMaxRequests(),
					rateLimitProperties.resolvedDrugSearchWindowSeconds()
			);
		}

		if (HttpMethod.POST.matches(method) && NOTIFICATION_TEST_PATH.equals(path)) {
			String subject = resolveAuthenticatedUserOrIp(request);
			return new RateLimitRule(
					"rate-limit:notifications:test:" + subject,
					rateLimitProperties.resolvedNotificationTestMaxRequests(),
					rateLimitProperties.resolvedNotificationTestWindowSeconds()
			);
		}

		if (HttpMethod.POST.matches(method)
				&& path != null
				&& PROFILE_IMAGE_UPLOAD_PATH_PATTERN.matcher(path).matches()) {
			String subject = resolveAuthenticatedUserOrIp(request);
			return new RateLimitRule(
					"rate-limit:profiles:image:" + subject,
					rateLimitProperties.resolvedProfileImageMaxRequests(),
					rateLimitProperties.resolvedProfileImageWindowSeconds()
			);
		}

		return null;
	}

	private String resolveAuthenticatedUserOrIp(HttpServletRequest request) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null
				&& authentication.isAuthenticated()
				&& authentication.getPrincipal() instanceof CustomUserPrincipal principal
				&& principal.userId() != null) {
			return "user:" + principal.userId();
		}
		return "ip:" + resolveClientIp(request);
	}

	private String resolveClientIp(HttpServletRequest request) {
		String forwardedFor = request.getHeader("X-Forwarded-For");
		if (StringUtils.hasText(forwardedFor)) {
			String firstIp = forwardedFor.split(",")[0].trim();
			if (StringUtils.hasText(firstIp)) {
				return firstIp;
			}
		}
		String remoteAddr = request.getRemoteAddr();
		return StringUtils.hasText(remoteAddr) ? remoteAddr.trim() : "unknown";
	}

	private record RateLimitRule(
			String key,
			int maxRequests,
			long windowSeconds
	) {
	}
}
