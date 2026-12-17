package com.yakieum.global.error;

import lombok.Getter;

/**
 * 도메인 비즈니스 규칙 위반 시 서비스 계층에서 발생시키는 공통 런타임 예외를 정의한다.
 * {@link GlobalExceptionHandler}가 이 예외를 포착해 {@link ErrorCode}에 정의된 HTTP 상태 코드와
 * 표준 {@code ApiResponse} JSON 응답으로 변환한다.
 */
@Getter
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;

	/**
	 * {@link ErrorCode}의 기본 메시지를 사용하는 비즈니스 예외를 생성한다.
	 *
	 * @param errorCode 위반된 비즈니스 규칙에 대응하는 표준 에러 코드
	 */
	public BusinessException(ErrorCode errorCode) {
		super(errorCode.getMessage());
		this.errorCode = errorCode;
	}

	/**
	 * {@link ErrorCode}의 상태·코드는 유지하되 상황별 상세 메시지를 재정의한 비즈니스 예외를 생성한다.
	 *
	 * @param errorCode     위반된 비즈니스 규칙에 대응하는 표준 에러 코드
	 * @param customMessage 기본 메시지 대신 클라이언트에 전달할 상세 오류 메시지
	 */
	public BusinessException(ErrorCode errorCode, String customMessage) {
		super(customMessage);
		this.errorCode = errorCode;
	}
}
