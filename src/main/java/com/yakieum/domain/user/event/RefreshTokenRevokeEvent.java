package com.yakieum.domain.user.event;

/**
 * 비밀번호 변경·재설정·회원탈퇴 등 인증 상태를 무효화해야 하는 도메인 트랜잭션 완료 시 발행하는 이벤트다.
 * {@link RefreshTokenEventListener}가 트랜잭션 커밋 이후({@code AFTER_COMMIT}) 수신해
 * Redis Refresh Token과 기존 Access Token을 일괄 폐기한다.
 *
 * @param userId 세션을 무효화할 대상 회원 ID
 */
public record RefreshTokenRevokeEvent(Long userId) {
}
