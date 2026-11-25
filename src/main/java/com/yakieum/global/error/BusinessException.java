package com.yakieum.global.error;

import lombok.Getter;

/**
 * 도메인 비즈니스 규칙 위반 시 발생시키는 공통 커스텀 예외.
 */
@Getter
public class BusinessException extends RuntimeException {

	private final ErrorCode errorCode;

	public BusinessException(ErrorCode errorCode) {
		super(errorCode.getMessage());
		this.errorCode = errorCode;
	}

	public BusinessException(ErrorCode errorCode, String customMessage) {
		super(customMessage);
		this.errorCode = errorCode;
	}
}
