package com.yakieum.global.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yakieum.global.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.Getter;

/**
 * 전체 REST API의 응답을 단일 JSON 구조로 표준화한다.
 * 도메인 컨트롤러뿐 아니라 {@code GlobalExceptionHandler}와 보안·Rate Limit 필터의
 * 오류 응답 직렬화에도 공통으로 사용한다.
 *
 * @param <T> 응답 데이터({@code data}) 타입
 */
@Getter
public class ApiResponse<T> {

	private static final String SUCCESS_CODE = "SUCCESS";
	private static final String DEFAULT_SUCCESS_MESSAGE = "요청을 성공적으로 처리했습니다.";

	private final boolean success;
	private final String code;
	private final String message;
	private final T data;

	// 필드 검증 오류가 없는 일반 응답에서는 JSON 페이로드 크기를 줄이기 위해 필드를 생략한다.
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
	 * 기본 성공 메시지와 데이터를 포함한 성공 응답을 생성한다.
	 *
	 * @param data 응답 본문에 담을 비즈니스 데이터 (null 허용)
	 * @param <T>  응답 데이터 타입
	 * @return {@code success=true} 상태의 표준 응답 객체
	 */
	public static <T> ApiResponse<T> ok(T data) {
		return new ApiResponse<>(true, SUCCESS_CODE, DEFAULT_SUCCESS_MESSAGE, data, null);
	}

	/**
	 * 반환 데이터 없이 기본 성공 메시지만 포함한 성공 응답을 생성한다.
	 *
	 * @return {@code data=null} 상태의 표준 성공 응답 객체
	 */
	public static ApiResponse<Void> ok() {
		return new ApiResponse<>(true, SUCCESS_CODE, DEFAULT_SUCCESS_MESSAGE, null, null);
	}

	/**
	 * 사용자 정의 메시지와 데이터를 포함한 성공 응답을 생성한다.
	 *
	 * @param message 클라이언트에 전달할 성공 안내 메시지
	 * @param data    응답 본문에 담을 비즈니스 데이터 (null 허용)
	 * @param <T>     응답 데이터 타입
	 * @return {@code success=true} 상태의 표준 응답 객체
	 */
	public static <T> ApiResponse<T> ok(String message, T data) {
		return new ApiResponse<>(true, SUCCESS_CODE, message, data, null);
	}

	/**
	 * 표준 {@link ErrorCode}의 코드와 기본 메시지로 실패 응답을 생성한다.
	 *
	 * @param errorCode 표준 도메인·공통 에러 코드
	 * @return {@code success=false} 상태의 표준 실패 응답 객체
	 */
	public static ApiResponse<Void> error(ErrorCode errorCode) {
		return new ApiResponse<>(false, errorCode.getCode(), errorCode.getMessage(), null, null);
	}

	/**
	 * 표준 {@link ErrorCode}의 코드에 상황별 사용자 정의 메시지를 결합한 실패 응답을 생성한다.
	 *
	 * @param errorCode     표준 에러 코드
	 * @param customMessage 기본 메시지 대신 노출할 상세 오류 메시지
	 * @return {@code success=false} 상태의 표준 실패 응답 객체
	 */
	public static ApiResponse<Void> error(ErrorCode errorCode, String customMessage) {
		return new ApiResponse<>(false, errorCode.getCode(), customMessage, null, null);
	}

	/**
	 * {@link ErrorCode}에 정의되지 않은 필터 계층 오류(예: Rate Limit 429)를
	 * 코드 문자열과 메시지로 직접 지정해 실패 응답을 생성한다.
	 *
	 * @param code    기계 판독용 오류 코드 문자열
	 * @param message 클라이언트에 전달할 오류 메시지
	 * @return {@code success=false} 상태의 표준 실패 응답 객체
	 */
	public static ApiResponse<Void> error(String code, String message) {
		return new ApiResponse<>(false, code, message, null, null);
	}

	/**
	 * 표준 {@link ErrorCode}와 입력값 필드별 검증 오류 목록을 포함한 실패 응답을 생성한다.
	 *
	 * @param errorCode 표준 에러 코드
	 * @param errors    검증에 실패한 필드별 상세 오류 목록
	 * @return {@code errors} 배열이 채워진 표준 실패 응답 객체
	 */
	public static ApiResponse<Void> error(ErrorCode errorCode, List<FieldErrorDetail> errors) {
		return new ApiResponse<>(false, errorCode.getCode(), errorCode.getMessage(), null, errors);
	}

	/**
	 * 입력값 검증 실패 시 개별 필드의 오류 상세 정보를 담는다.
	 *
	 * @param field  검증에 실패한 요청 필드명
	 * @param value  거부된 입력값 문자열 (null 입력은 빈 문자열로 정규화한다)
	 * @param reason 검증 실패 사유 메시지
	 */
	public record FieldErrorDetail(
			String field,
			String value,
			String reason
	) {
	}
}
