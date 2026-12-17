package com.yakieum.domain.profile.entity;

/**
 * 특정 프로필에 대한 현재 요청 회원의 최종 RBAC 접근 역할을 구분하는 Enum이다 (API_SPEC.md 5.1~5.3절).
 *
 * <p>프로필 소유자(OWNER)와 공유 수락 보호자(ShareRole에서 변환되는 CAREGIVER_EDITOR, VIEWER)를 단일 역할 모델로 통합해
 * 권한 검증과 API 응답의 {@code myRole} 필드에 사용한다.
 */
public enum ProfileRole {
	/**
	 * 프로필을 생성한 소유자 역할이다. 조회·수정·삭제와 보호자 공유 관리 권한을 모두 보유한다.
	 */
	OWNER,

	/**
	 * 복약 대리 체크와 약물·스케줄·프로필 슬롯 수정 권한을 위임받은 공동 보호자 역할이다.
	 */
	CAREGIVER_EDITOR,

	/**
	 * 복약 현황 열람과 미복용 알림 수신만 가능한 조회 전용 보호자 역할이다.
	 */
	VIEWER;

	/**
	 * 소유자 전용 작업(프로필 삭제, 공유 초대·권한 관리 등)을 수행할 수 있는지 반환한다.
	 */
	public boolean isOwner() {
		return this == OWNER;
	}

	/**
	 * 프로필·약물·스케줄·복약 기록 등 쓰기 및 수정 권한(OWNER, CAREGIVER_EDITOR)을 보유하는지 반환한다.
	 */
	public boolean canEdit() {
		return this == OWNER || this == CAREGIVER_EDITOR;
	}

	/**
	 * 공유 보호자 권한({@link ShareRole})을 통합 프로필 접근 역할({@link ProfileRole})로 변환한다.
	 */
	public static ProfileRole fromShareRole(ShareRole shareRole) {
		return switch (shareRole) {
			case CAREGIVER_EDITOR -> CAREGIVER_EDITOR;
			case VIEWER -> VIEWER;
		};
	}
}
