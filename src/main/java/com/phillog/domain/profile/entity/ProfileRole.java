package com.phillog.domain.profile.entity;

/**
 * 특정 프로필에 대한 현재 사용자의 접근 역할 구분 Enum.
 * API_SPEC.md 5.1~5.3절의 myRole 응답 값 및 권한 검증에 사용한다.
 */
public enum ProfileRole {
	/**
	 * 프로필 생성 소유자 (조회, 수정, 삭제, 공유 관리 모두 가능).
	 */
	OWNER,

	/**
	 * 복약 대리 체크 및 약물·스케줄·프로필 슬롯 수정이 가능한 공동 보호자.
	 */
	CAREGIVER_EDITOR,

	/**
	 * 복약 현황 열람 및 미복용 알림 수신만 가능한 보호자.
	 */
	VIEWER;

	public boolean isOwner() {
		return this == OWNER;
	}

	public boolean canEdit() {
		return this == OWNER || this == CAREGIVER_EDITOR;
	}

	public static ProfileRole fromShareRole(ShareRole shareRole) {
		return switch (shareRole) {
			case CAREGIVER_EDITOR -> CAREGIVER_EDITOR;
			case VIEWER -> VIEWER;
		};
	}
}
