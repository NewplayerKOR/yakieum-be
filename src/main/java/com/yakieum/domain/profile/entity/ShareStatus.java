package com.yakieum.domain.profile.entity;

/**
 * 프로필 공유 초대 및 위임 생명주기 상태를 구분하는 Enum이다.
 *
 * <p>초대 발급 시 {@link #PENDING}으로 시작하며 수락 시 {@link #ACCEPTED}, 회수 또는 탈퇴 시 {@link #REVOKED}로 전환된다.
 */
public enum ShareStatus {
	/**
	 * 초대 코드가 발급되어 보호자의 수락을 기다리는 대기 상태이다.
	 */
	PENDING,

	/**
	 * 보호자가 초대를 수락해 프로필 접근과 알림 수신이 활성화된 상태이다.
	 */
	ACCEPTED,

	/**
	 * 소유자의 권한 회수 또는 보호자의 공유 탈퇴로 접근이 차단된 상태이다.
	 */
	REVOKED
}
