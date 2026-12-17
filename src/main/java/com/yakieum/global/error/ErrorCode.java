package com.yakieum.global.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 약이음(yakieum) 전체 도메인의 39개 표준 에러 코드 카탈로그를 정의한다.
 * {@link BusinessException}, {@link GlobalExceptionHandler}, 보안 핸들러가 참조해
 * HTTP 상태 코드, 기계 판독용 오류 코드, 사용자 노출 기본 메시지를 일관되게 매핑한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

	// 공통 (Common)
	COMMON_INVALID_INPUT(HttpStatus.BAD_REQUEST, "COMMON_INVALID_INPUT", "입력값이 올바르지 않습니다."),
	COMMON_METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "COMMON_METHOD_NOT_ALLOWED", "지원하지 않는 HTTP 메서드입니다."),
	COMMON_INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "COMMON_INTERNAL_ERROR", "서버 내부 오류가 발생했습니다."),

	// 인증/회원 (Auth & User)
	AUTH_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "AUTH_UNAUTHORIZED", "인증이 필요하거나 토큰이 만료되었습니다."),
	AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS", "이메일 또는 비밀번호가 일치하지 않습니다."),
	AUTH_REFRESH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "AUTH_REFRESH_TOKEN_EXPIRED", "리프레시 토큰이 만료되었거나 유효하지 않습니다."),
	AUTH_OAUTH2_EXCHANGE_FAILED(HttpStatus.BAD_REQUEST, "AUTH_OAUTH2_EXCHANGE_FAILED", "소셜 로그인 인증 정보 교환에 실패했습니다."),
	USER_EMAIL_DUPLICATED(HttpStatus.CONFLICT, "USER_EMAIL_DUPLICATED", "이미 가입된 이메일입니다."),
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "사용자를 찾을 수 없습니다."),
	USER_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "USER_PASSWORD_MISMATCH", "현재 비밀번호가 일치하지 않습니다."),
	USER_PASSWORD_CHANGE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "USER_PASSWORD_CHANGE_NOT_ALLOWED", "소셜 로그인 계정은 비밀번호를 변경할 수 없습니다."),
	AUTH_PASSWORD_RESET_TOKEN_INVALID(
			HttpStatus.BAD_REQUEST,
			"AUTH_PASSWORD_RESET_TOKEN_INVALID",
			"비밀번호 재설정 토큰이 유효하지 않거나 만료되었습니다."
	),
	AUTH_EMAIL_VERIFICATION_INVALID(
			HttpStatus.BAD_REQUEST,
			"AUTH_EMAIL_VERIFICATION_INVALID",
			"이메일 인증코드 또는 인증 토큰이 유효하지 않거나 만료되었습니다."
	),
	AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED(
			HttpStatus.BAD_REQUEST,
			"AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED",
			"이메일 인증코드 입력 허용 횟수(5회)를 초과했습니다. 인증코드를 다시 요청해 주세요."
	),
	AUTH_EMAIL_VERIFICATION_COOLDOWN(
			HttpStatus.TOO_MANY_REQUESTS,
			"AUTH_EMAIL_VERIFICATION_COOLDOWN",
			"인증코드 재발송 대기 시간 중이거나 일일 발송 한도를 초과했습니다. 잠시 후 다시 시도해 주세요."
	),
	AUTH_EMAIL_SEND_FAILED(
			HttpStatus.BAD_GATEWAY,
			"AUTH_EMAIL_SEND_FAILED",
			"인증 메일 발송에 실패했습니다. 잠시 후 다시 시도해 주세요."
	),

	// 프로필/공유 (Profile & Share)
	PROFILE_NOT_FOUND(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "프로필을 찾을 수 없습니다."),
	PROFILE_ACCESS_DENIED(HttpStatus.FORBIDDEN, "PROFILE_ACCESS_DENIED", "해당 프로필에 대한 접근 권한이 없습니다."),
	PROFILE_OWNER_ONLY(HttpStatus.FORBIDDEN, "PROFILE_OWNER_ONLY", "프로필 소유자만 수행할 수 있는 작업입니다."),
	PROFILE_SELF_DELETE_FORBIDDEN(HttpStatus.BAD_REQUEST, "PROFILE_SELF_DELETE_FORBIDDEN", "기본 본인(SELF) 프로필은 삭제할 수 없습니다."),
	SHARE_INVITE_INVALID(HttpStatus.BAD_REQUEST, "SHARE_INVITE_INVALID", "유효하지 않거나 만료된 초대 코드입니다."),
	SHARE_ALREADY_MEMBER(HttpStatus.CONFLICT, "SHARE_ALREADY_MEMBER", "이미 해당 프로필을 공유받고 있거나 소유자입니다."),

	// 공공데이터 (Drug)
	DRUG_NOT_FOUND(HttpStatus.NOT_FOUND, "DRUG_NOT_FOUND", "의약품 정보를 찾을 수 없습니다."),
	DRUG_EXTERNAL_API_ERROR(HttpStatus.BAD_GATEWAY, "DRUG_EXTERNAL_API_ERROR", "외부 의약품 공공데이터 서버 연동에 실패했습니다."),

	// 복용약물 (Medication)
	MEDICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "MEDICATION_NOT_FOUND", "복용 약물 정보를 찾을 수 없습니다."),
	MEDICATION_NOT_PRN(HttpStatus.BAD_REQUEST, "MEDICATION_NOT_PRN", "필요시 복용(PRN) 약물이 아닙니다."),

	// 스케줄 (Schedule)
	SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "SCHEDULE_NOT_FOUND", "복약 스케줄을 찾을 수 없습니다."),
	SCHEDULE_INVALID_CONFIG(HttpStatus.BAD_REQUEST, "SCHEDULE_INVALID_CONFIG", "스케줄 설정값이 유형과 맞지 않습니다."),

	// 복약기록 (IntakeLog / PrnIntakeLog)
	INTAKE_LOG_NOT_FOUND(HttpStatus.NOT_FOUND, "INTAKE_LOG_NOT_FOUND", "복약 기록을 찾을 수 없습니다."),
	INTAKE_SNOOZE_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "INTAKE_SNOOZE_LIMIT_EXCEEDED", "다시 알림(Snooze) 최대 횟수(3회)를 초과했습니다."),
	INTAKE_INVALID_STATUS_TRANSITION(HttpStatus.BAD_REQUEST, "INTAKE_INVALID_STATUS_TRANSITION", "현재 상태에서 요청한 상태로 변경할 수 없습니다."),
	PRN_SAFETY_GUARD_TRIGGERED(HttpStatus.CONFLICT, "PRN_SAFETY_GUARD_TRIGGERED", "PRN 최소 복용 간격 또는 1일 최대 횟수를 초과했습니다."),
	PRN_INTAKE_LOG_NOT_FOUND(HttpStatus.NOT_FOUND, "PRN_INTAKE_LOG_NOT_FOUND", "필요시 복용 기록을 찾을 수 없습니다."),

	// 알림 (Notification)
	NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", "알림 이력을 찾을 수 없습니다."),

	// 이상반응 (SymptomLog)
	SYMPTOM_LOG_NOT_FOUND(HttpStatus.NOT_FOUND, "SYMPTOM_LOG_NOT_FOUND", "증상·이상반응 기록을 찾을 수 없습니다."),

	// OCR (Prescription OCR)
	OCR_INVALID_IMAGE(
			HttpStatus.BAD_REQUEST,
			"OCR_INVALID_IMAGE",
			"지원하지 않는 이미지 형식이거나 파일 크기가 제한(10MB)을 초과했습니다."
	),
	OCR_EXTERNAL_API_ERROR(
			HttpStatus.BAD_GATEWAY,
			"OCR_EXTERNAL_API_ERROR",
			"외부 처방전 OCR 분석 서버 연동에 실패했습니다."
	),

	// 프로필/스토리지 (Profile Image & Cloudflare R2 Storage)
	PROFILE_IMAGE_INVALID(
			HttpStatus.BAD_REQUEST,
			"PROFILE_IMAGE_INVALID",
			"지원하지 않는 프로필 이미지 형식이거나 파일 크기가 제한(5MB)을 초과했습니다."
	),
	STORAGE_UPLOAD_FAILED(
			HttpStatus.BAD_GATEWAY,
			"STORAGE_UPLOAD_FAILED",
			"프로필 이미지 저장소(Cloudflare R2) 연동에 실패했습니다."
	);

	private final HttpStatus status;
	private final String code;
	private final String message;
}
