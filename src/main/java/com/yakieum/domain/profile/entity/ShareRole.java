package com.yakieum.domain.profile.entity;

/**
 * 프로필 공유 보호자 권한 구분 Enum.
 */
public enum ShareRole {
	/**
	 * 복약 대리 체크 및 약물·스케줄 등록/수정 가능 권한.
	 */
	CAREGIVER_EDITOR,

	/**
	 * 복약 현황 열람 및 미복용 알림 수신 전용 권한.
	 */
	VIEWER
}
