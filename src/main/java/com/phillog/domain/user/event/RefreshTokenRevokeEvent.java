package com.phillog.domain.user.event;

/**
 * 비밀번호 변경·회원탈퇴 등 도메인 트랜잭션 커밋 이후(AFTER_COMMIT) Redis Refresh Token 폐기를 트리거하는 이벤트.
 */
public record RefreshTokenRevokeEvent(Long userId) {
}
