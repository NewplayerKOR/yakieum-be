package com.yakieum.global.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 매 요청마다 {@code Authorization} 헤더의 Bearer Access Token을 검증해
 * {@link SecurityContextHolder}에 인증 정보를 등록한다.
 * Spring Security 필터 체인에서 {@code UsernamePasswordAuthenticationFilter} 앞,
 * {@link RateLimitFilter} 앞에 위치해 인증 이후 단계가 회원 식별자를 활용할 수 있게 한다.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

	private static final String BEARER_PREFIX = "Bearer ";
	private static final String ROLE_USER = "ROLE_USER";

	private final JwtTokenProvider jwtTokenProvider;
	// @WebMvcTest 등 Redis/TokenRevocationService 빈이 없는 슬라이스 테스트에서도 필터가 동작하도록 지연 조회한다.
	private final ObjectProvider<TokenRevocationService> tokenRevocationServiceProvider;

	/**
	 * Bearer Access Token을 추출·검증하고 Redis 무효화 여부를 대조한 뒤 인증 주체를 SecurityContext에 등록한다.
	 * 토큰이 없거나 유효하지 않거나 무효화된 경우 예외를 던지지 않고 익명 상태로 다음 필터에 위임해,
	 * 공개 엔드포인트는 통과시키고 보호된 엔드포인트만 {@link JwtAuthenticationEntryPoint}가 401로 차단하게 한다.
	 *
	 * @param request     현재 HTTP 요청
	 * @param response    현재 HTTP 응답
	 * @param filterChain 다음 서블릿 필터 체인
	 * @throws ServletException 서블릿 처리 예외가 발생한 경우
	 * @throws IOException      입출력 오류가 발생한 경우
	 */
	@Override
	protected void doFilterInternal(
			HttpServletRequest request,
			HttpServletResponse response,
			FilterChain filterChain
	) throws ServletException, IOException {
		// 1단계: Authorization 헤더에서 Bearer 접두사를 제거해 원시 JWT 문자열을 추출한다.
		String token = resolveToken(request);

		// 2단계: 서명·만료·ACCESS 토큰 타입을 검증하고 유효한 경우에만 무효화 대조를 수행한다.
		if (StringUtils.hasText(token) && jwtTokenProvider.validateAccessToken(token)) {
			CustomUserPrincipal principal = jwtTokenProvider.getUserPrincipal(token);
			// 3단계: 로그아웃·비밀번호 변경·회원탈퇴로 Redis에 기록된 무효화 시각 이전 발급 토큰인지 확인한다.
			TokenRevocationService tokenRevocationService = tokenRevocationServiceProvider.getIfAvailable();
			boolean revoked = tokenRevocationService != null
					&& tokenRevocationService.isAccessTokenRevoked(
							principal.userId(),
							jwtTokenProvider.getIssuedAtEpochMillis(token)
					);

			// 4단계: 무효화되지 않은 정상 토큰이면 ROLE_USER 권한으로 SecurityContext에 인증 정보를 등록한다.
			if (!revoked) {
				UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
						principal,
						null,
						List.of(new SimpleGrantedAuthority(ROLE_USER))
				);
				authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
				SecurityContextHolder.getContext().setAuthentication(authentication);
			}
		}

		filterChain.doFilter(request, response);
	}

	private String resolveToken(HttpServletRequest request) {
		String bearerToken = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (StringUtils.hasText(bearerToken) && bearerToken.startsWith(BEARER_PREFIX)) {
			return bearerToken.substring(BEARER_PREFIX.length()).trim();
		}
		return null;
	}
}
