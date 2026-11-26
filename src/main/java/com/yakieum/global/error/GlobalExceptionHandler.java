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
 * 컨트롤러 전역에서 발생하는 예외를 포착하여 표준 ApiResponse 포맷으로 반환하는 핸들러.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	/**
	 * 비즈니스 로직 예외(BusinessException)를 처리한다.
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
	 * @Valid 또는 바인딩 검증 실패 예외를 처리하고 필드별 상세 오류 목록을 반환한다.
	 */
	@ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
	public ResponseEntity<ApiResponse<Void>> handleValidationException(BindException ex) {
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
	 * 잘못된 요청 본문(JSON 파싱 오류), 필수 파라미터 누락, 타입 불일치 예외를 처리한다.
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
	 * 업로드 파일 크기 초과 예외를 요청 경로에 맞는 표준 이미지 오류(PROFILE_IMAGE_INVALID / OCR_INVALID_IMAGE)로 처리한다.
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
	 * 지원하지 않는 HTTP Method 호출 예외를 처리한다.
	 */
	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ApiResponse<Void>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
		log.warn("Method not allowed: {}", ex.getMessage());
		return ResponseEntity
				.status(ErrorCode.COMMON_METHOD_NOT_ALLOWED.getStatus())
				.body(ApiResponse.error(ErrorCode.COMMON_METHOD_NOT_ALLOWED));
	}

	/**
	 * 예상하지 못한 서버 내부 런타임 예외를 처리한다.
	 */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<ApiResponse<Void>> handleException(Exception ex) {
		log.error("Unhandled internal server error", ex);
		return ResponseEntity
				.status(ErrorCode.COMMON_INTERNAL_ERROR.getStatus())
				.body(ApiResponse.error(ErrorCode.COMMON_INTERNAL_ERROR));
	}
}
