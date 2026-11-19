package com.phillog.global.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.phillog.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.Getter;

/**
 * 전체 REST API의 단일 JSON 응답 구조를 표준화하는 공통 응답 래퍼.
 *
 * @param <T> 응답 데이터(data) 타입
 */
@Getter
public class ApiResponse<T> {

	private static final String SUCCESS_CODE = "SUCCESS";
	private static final String DEFAULT_SUCCESS_MESSAGE = "요청을 성공적으로 처리했습니다.";

	private final boolean success;
	private final String code;
	private final String message;
	private final T data;

	@JsonInclude(JsonInclude.Include.NON_NULL)
	private final List<FieldErrorDetail> errors;

	private final OffsetDateTime timestamp;

	private ApiResponse(
			boolean success,
			String code,
			String message,
			T data,
			List<FieldErrorDetail> errors
	) {
		this.success = success;
		this.code = code;
		this.message = message;
		this.data = data;
		this.errors = errors;
		this.timestamp = OffsetDateTime.now();
	}

	/**
	 * 기본 성공 메시지와 함께 데이터를 포함한 성공 응답을 생성한다.
	 */
	public static <T> ApiResponse<T> ok(T data) {
		return new ApiResponse<>(true, SUCCESS_CODE, DEFAULT_SUCCESS_MESSAGE, data, null);
	}

	/**
	 * 반환 데이터가 없는(null) 성공 응답을 생성한다.
	 */
	public static ApiResponse<Void> ok() {
		return new ApiResponse<>(true, SUCCESS_CODE, DEFAULT_SUCCESS_MESSAGE, null, null);
	}

	/**
	 * 사용자 정의 메시지와 데이터를 포함한 성공 응답을 생성한다.
	 */
	public static <T> ApiResponse<T> ok(String message, T data) {
		return new ApiResponse<>(true, SUCCESS_CODE, message, data, null);
	}

	/**
	 * 표준 ErrorCode 기반 실패 응답을 생성한다.
	 */
	public static ApiResponse<Void> error(ErrorCode errorCode) {
		return new ApiResponse<>(false, errorCode.getCode(), errorCode.getMessage(), null, null);
	}

	/**
	 * 표준 ErrorCode와 커스텀 메시지를 포함한 실패 응답을 생성한다.
	 */
	public static ApiResponse<Void> error(ErrorCode errorCode, String customMessage) {
		return new ApiResponse<>(false, errorCode.getCode(), customMessage, null, null);
	}

	/**
	 * 코드 문자열과 메시지를 직접 지정해 실패 응답을 생성한다 (예: Rate Limiting 429 응답).
	 */
	public static ApiResponse<Void> error(String code, String message) {
		return new ApiResponse<>(false, code, message, null, null);
	}

	/**
	 * 표준 ErrorCode와 필드 검증 오류 목록을 포함한 실패 응답을 생성한다.
	 */
	public static ApiResponse<Void> error(ErrorCode errorCode, List<FieldErrorDetail> errors) {
		return new ApiResponse<>(false, errorCode.getCode(), errorCode.getMessage(), null, errors);
	}

	/**
	 * 입력값 검증 실패 시 개별 필드의 오류 상세 정보를 담는 레코드.
	 */
	public record FieldErrorDetail(
			String field,
			String value,
			String reason
	) {
	}
}
