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
 * 남용에 취약한 8개 핵심 API에 IP 또는 인증 회원 기준 Redis Rate Limit(429 Too Many Requests)을 적용한다.
 *
 * <p>Spring Security 필터 체인에서 {@link JwtAuthenticationFilter} 직후에 실행한다.
 * 미인증 인증 API 5종(로그인·회원가입·이메일 인증 요청/확인·비밀번호 재설정 요청)은 클라이언트 IP로,
 * 인증 API 3종(의약품 검색·테스트 알림·프로필 이미지 업로드)은 {@link SecurityContextHolder}의 회원 ID를
 * 우선 식별자로 사용해 공유 NAT 환경에서의 불필요한 차단을 줄인다.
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
	// @WebMvcTest 등 RedisRateLimiter 빈이 없는 슬라이스 테스트에서도 필터 체인을 유지하기 위해 지연 조회한다.
	private final ObjectProvider<RedisRateLimiter> redisRateLimiterProvider;
	private final JsonMapper jsonMapper;

	/**
	 * 요청 경로가 보호 대상 규칙과 일치하면 Redis 카운터를 증가시키고 잔여 허용량을 응답 헤더에 기록한다.
	 * 한도를 초과하면 {@code Retry-After} 헤더와 429 표준 JSON 오류를 직접 기록하고 필터 체인을 즉시 종료한다.
	 *
	 * @param request     현재 HTTP 요청
	 * @param response    Rate Limit 헤더 및 초과 시 429 JSON 본문을 기록할 HTTP 응답
	 * @param filterChain 다음 서블릿 필터 체인
	 * @throws ServletException 서블릿 처리 예외가 발생한 경우
	 * @throws IOException      429 응답 스트림 쓰기 중 입출력 오류가 발생한 경우
	 */
	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		// 1단계: 기능 비활성화 또는 RedisRateLimiter 미등록 환경이면 Rate Limit 검사를 생략한다.
		RedisRateLimiter redisRateLimiter = redisRateLimiterProvider.getIfAvailable();
		if (!rateLimitProperties.isEnabled() || redisRateLimiter == null) {
			filterChain.doFilter(request, response);
			return;
		}

		// 2단계: HTTP 메서드·URI가 8개 보호 경로 중 하나와 일치하는지 판별한다.
		RateLimitRule rule = resolveRule(request);
		if (rule == null) {
			filterChain.doFilter(request, response);
			return;
		}

		// 3단계: Redis 고정 윈도우 카운터를 조회·소비하고 허용 한도와 잔여 횟수를 응답 헤더에 노출한다.
		RateLimitDecision decision = redisRateLimiter.checkAndConsume(
				rule.key(),
				rule.maxRequests(),
				rule.windowSeconds()
		);

		response.setHeader(HEADER_RATE_LIMIT, String.valueOf(decision.limit()));
		response.setHeader(HEADER_RATE_LIMIT_REMAINING, String.valueOf(decision.remaining()));

		// 4단계: 한도 초과 시 컨트롤러로 진입하지 않고 429 표준 ApiResponse JSON을 직접 반환한다.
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

	/**
	 * 요청 메서드와 URI에 대응하는 Rate Limit 키·한도·윈도우 규칙을 계산한다.
	 * 보호 대상이 아닌 경로는 {@code null}을 반환한다.
	 */
	private RateLimitRule resolveRule(HttpServletRequest request) {
		String method = request.getMethod();
		String path = request.getRequestURI();

		// 미인증 공개 인증 엔드포인트 5종: 계정 대입·메일 폭탄 방지를 위해 클라이언트 IP 단위로 제한한다.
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

		// 인증 기반 고비용·외부 연동 엔드포인트 3종: 회원 ID를 우선 사용하고 미인증 상태면 IP로 폴백한다.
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

	// JwtAuthenticationFilter가 채운 인증 주체가 있으면 회원 ID를, 없으면 IP를 식별자로 선택한다.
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

	// Cloud Run 등 리버스 프록시 환경에서 원 클라이언트 IP를 식별하기 위해 X-Forwarded-For의 첫 번째 IP를 우선 사용한다.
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
