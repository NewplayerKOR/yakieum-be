package com.yakieum.global.error;

import com.yakieum.global.common.ApiResponse;
import com.yakieum.global.common.ApiResponse.FieldErrorDetail;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * Spring MVC 컨트롤러 및 서비스 계층에서 전파되는 예외를 포착해 표준 {@link ApiResponse} JSON 응답으로 변환한다.
 * 서블릿 필터 계층의 미인증(401)·권한 거부(403)·요청 제한(429)은 DispatcherServlet 진입 전에
 * {@code JwtAuthenticationEntryPoint}, {@code JwtAccessDeniedHandler}, {@code RateLimitFilter}가 직접 응답한다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	/**
	 * 도메인 서비스가 발생시킨 {@link BusinessException}을 해당 {@link ErrorCode}의 HTTP 상태와 메시지로 반환한다.
	 *
	 * @param ex 발생한 비즈니스 예외
	 * @return {@link ErrorCode} 기반 표준 실패 응답
	 */
	@ExceptionHandler(BusinessException.class)
	public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex) {
		ErrorCode errorCode = ex.getErrorCode();
		log.warn("BusinessException occurred: code={}, message={}", errorCode.getCode(), ex.getMessage());
		return ResponseEntity
				.status(errorCode.getStatus())
				.body(ApiResponse.error(errorCode, ex.getMessage()));
	}

	/**
	 * {@code @Valid} 요청 본문 검증 및 쿼리·폼 바인딩 실패를 포착해 필드별 상세 오류 목록을 반환한다.
	 *
	 * @param ex Bean Validation 또는 데이터 바인딩 예외
	 * @return {@code 400 Bad Request}와 {@link FieldErrorDetail} 목록을 담은 실패 응답
	 */
	@ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
	public ResponseEntity<ApiResponse<Void>> handleValidationException(BindException ex) {
		// null 입력값은 클라이언트 파싱 편의를 위해 빈 문자열로 정규화한다.
		List<FieldErrorDetail> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
				.map(error -> new FieldErrorDetail(
						error.getField(),
						error.getRejectedValue() == null ? "" : String.valueOf(error.getRejectedValue()),
						error.getDefaultMessage()
				))
				.toList();

		log.warn("Validation failed: errors={}", fieldErrors);
		return ResponseEntity
				.status(ErrorCode.COMMON_INVALID_INPUT.getStatus())
				.body(ApiResponse.error(ErrorCode.COMMON_INVALID_INPUT, fieldErrors));
	}

	/**
	 * JSON 역직렬화 오류, 필수 파라미터·멀티파트 누락, 파라미터 타입 불일치 예외를 처리한다.
	 * 내부 파서·프레임워크 상세 메시지는 로그에만 기록하고 클라이언트에는 일반 입력 오류만 반환한다.
	 *
	 * @param ex 발생한 요청 파싱·바인딩 예외
	 * @return {@code 400 Bad Request} 표준 실패 응답
	 */
	@ExceptionHandler({
			HttpMessageNotReadableException.class,
			MissingServletRequestParameterException.class,
			MissingServletRequestPartException.class,
			MethodArgumentTypeMismatchException.class
	})
	public ResponseEntity<ApiResponse<Void>> handleBadRequestException(Exception ex) {
		log.warn("Bad request parameter or body: {}", ex.getMessage());
		return ResponseEntity
				.status(ErrorCode.COMMON_INVALID_INPUT.getStatus())
				.body(ApiResponse.error(ErrorCode.COMMON_INVALID_INPUT));
	}

	/**
	 * 서블릿 멀티파트 전역 크기 제한을 초과한 업로드 요청을 경로별 도메인 오류 코드로 변환한다.
	 * 컨트롤러 진입 전에 멀티파트 파서가 예외를 발생시키므로 요청 URI를 기준으로
	 * 프로필 이미지(5MB 제한)와 처방전 OCR 이미지(10MB 제한) 오류 코드를 분기한다.
	 *
	 * @param ex      멀티파트 업로드 크기 초과 예외
	 * @param request 요청 URI 판별에 사용할 HTTP 요청 객체 (null 허용)
	 * @return 경로에 대응하는 {@code 400 Bad Request} 표준 실패 응답
	 */
	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ResponseEntity<ApiResponse<Void>> handleMaxUploadSizeExceeded(
			MaxUploadSizeExceededException ex,
			HttpServletRequest request
	) {
		log.warn("Upload file size exceeded: {}", ex.getMessage());
		String uri = request != null ? request.getRequestURI() : null;
		ErrorCode errorCode = isProfileImagePath(uri)
				? ErrorCode.PROFILE_IMAGE_INVALID
				: ErrorCode.OCR_INVALID_IMAGE;
		return ResponseEntity
				.status(errorCode.getStatus())
				.body(ApiResponse.error(errorCode));
	}

	private boolean isProfileImagePath(String uri) {
		return uri != null && uri.startsWith("/api/v1/profiles/") && uri.endsWith("/image");
	}

	/**
	 * 엔드포인트가 지원하지 않는 HTTP 메서드로 호출된 요청을 처리한다.
	 *
	 * @param ex HTTP 메서드 미지원 예외
	 * @return {@code 405 Method Not Allowed} 표준 실패 응답
	 */
	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ApiResponse<Void>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
		log.warn("Method not allowed: {}", ex.getMessage());
		return ResponseEntity
				.status(ErrorCode.COMMON_METHOD_NOT_ALLOWED.getStatus())
				.body(ApiResponse.error(ErrorCode.COMMON_METHOD_NOT_ALLOWED));
	}

	/**
	 * 개별 핸들러가 처리하지 못한 예상 외 런타임·시스템 예외를 포괄적으로 처리한다.
	 * 스택 트레이스와 내부 오류 원인은 서버 로그에만 기록하고 클라이언트에는 일반 500 오류만 노출한다.
	 *
	 * @param ex 처리되지 않은 최상위 예외
	 * @return {@code 500 Internal Server Error} 표준 실패 응답
	 */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiResponse<Void>> handleException(Exception ex) {
		log.error("Unhandled internal server error", ex);
		return ResponseEntity
				.status(ErrorCode.COMMON_INTERNAL_ERROR.getStatus())
				.body(ApiResponse.error(ErrorCode.COMMON_INTERNAL_ERROR));
	}
}
