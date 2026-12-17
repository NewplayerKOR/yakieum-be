package com.yakieum.global.security;

import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 미인증 요청이나 유효하지 않거나 무효화된 Access Token으로 보호된 리소스에 접근할 때
 * 401 표준 {@link ApiResponse} JSON 응답을 직접 반환한다.
 * Spring Security 필터 계층 예외는 {@code GlobalExceptionHandler} 이전에 처리되므로
 * 서블릿 응답 스트림에 표준 JSON 형식을 직접 직렬화한다.
 */
@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	/**
	 * {@link ErrorCode#AUTH_UNAUTHORIZED} 기반 401 JSON 오류 본문을 응답에 기록한다.
	 *
	 * @param request       현재 HTTP 요청
	 * @param response      401 JSON 응답을 직접 기록할 HTTP 응답 (상태·헤더·본문 변경 부수효과 발생)
	 * @param authException 발생한 인증 예외
	 * @throws IOException 응답 스트림 쓰기 중 입출력 오류가 발생한 경우
	 */
	@Override
	public void commence(
			HttpServletRequest request,
			HttpServletResponse response,
			AuthenticationException authException
	) throws IOException {
		ErrorCode errorCode = ErrorCode.AUTH_UNAUTHORIZED;
		response.setStatus(errorCode.getStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write(jsonMapper.writeValueAsString(ApiResponse.error(errorCode)));
	}
}
