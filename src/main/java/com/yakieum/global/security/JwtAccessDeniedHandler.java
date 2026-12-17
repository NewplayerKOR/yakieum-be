package com.yakieum.global.security;

import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 인증된 사용자가 권한이 없는 리소스에 접근하거나 내부 스케줄러 인가에 실패했을 때
 * 403 표준 {@link ApiResponse} JSON 응답을 직접 반환한다.
 * Spring Security 필터 체인의 인가 예외는 DispatcherServlet 진입 전에 발생해
 * {@code GlobalExceptionHandler}에 도달하지 않으므로 응답 스트림에 직접 직렬화한다.
 */
@Component
public class JwtAccessDeniedHandler implements AccessDeniedHandler {

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	/**
	 * {@link ErrorCode#PROFILE_ACCESS_DENIED} 기반 403 JSON 오류 본문을 응답에 기록한다.
	 *
	 * @param request               현재 HTTP 요청
	 * @param response              403 JSON 응답을 직접 기록할 HTTP 응답 (상태·헤더·본문 변경 부수효과 발생)
	 * @param accessDeniedException 발생한 접근 거부 예외
	 * @throws IOException 응답 스트림 쓰기 중 입출력 오류가 발생한 경우
	 */
	@Override
	public void handle(
			HttpServletRequest request,
			HttpServletResponse response,
			AccessDeniedException accessDeniedException
	) throws IOException {
		ErrorCode errorCode = ErrorCode.PROFILE_ACCESS_DENIED;
		response.setStatus(errorCode.getStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write(jsonMapper.writeValueAsString(ApiResponse.error(errorCode)));
	}
}
