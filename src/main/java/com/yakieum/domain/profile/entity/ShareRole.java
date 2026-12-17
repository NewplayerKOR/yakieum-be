package com.yakieum.domain.profile.entity;

/**
 * 프로필 소유자가 공유 보호자에게 위임할 수 있는 공유 권한 등급을 구분하는 Enum이다.
 *
 * <p>소유자 권한(OWNER)은 공유로 위임할 수 없으므로 {@link ProfileRole}과 분리해 정의한다.
 */
public enum ShareRole {
	/**
	 * 복약 대리 체크와 약물·스케줄·프로필 슬롯 등록 및 수정이 가능한 공동 보호자 권한이다.
	 */
	CAREGIVER_EDITOR,

	/**
	 * 복약 현황 열람과 미복용 알림 수신만 가능한 조회 전용 보호자 권한이다.
	 */
	VIEWER
}
