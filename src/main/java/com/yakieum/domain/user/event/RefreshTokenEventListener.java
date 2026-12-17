package com.yakieum.domain.user.event;

import com.yakieum.domain.user.repository.RefreshTokenRepository;
import com.yakieum.global.security.TokenRevocationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 도메인 트랜잭션 커밋 완료({@code AFTER_COMMIT}) 이후에 Redis Refresh Token 삭제와
 * 기존 Access Token 즉시 무효화({@code user:token-valid-after:{userId}})를 수행한다.
 * DB 롤백 시 외부 Redis만 먼저 반영되어 정상 세션이 오차단되는 데이터 불일치를 방지한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenEventListener {

	private final RefreshTokenRepository refreshTokenRepository;
	private final TokenRevocationService tokenRevocationService;

	/**
	 * 커밋 완료된 토큰 폐기 이벤트를 처리해 대상 회원의 모든 세션을 무효화한다.
	 * Refresh Token 삭제 중 Redis 예외가 발생하더라도 후속 Access Token 무효화까지 중단되지 않도록 예외를 격리한다.
	 *
	 * @param event 폐기 대상 회원 ID를 담은 도메인 이벤트
	 */
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRefreshTokenRevoke(RefreshTokenRevokeEvent event) {
		if (event == null || event.userId() == null) {
			return;
		}
		try {
			refreshTokenRepository.deleteByUserId(event.userId());
		} catch (RuntimeException e) {
			// Refresh Token 삭제 실패가 Access Token 즉시 무효화까지 막지 않도록 예외를 격리하고 로그만 남긴다.
			log.error("트랜잭션 커밋 후 Redis Refresh Token 폐기에 실패했습니다(userId={}): {}",
					event.userId(), e.getMessage(), e);
		}
		tokenRevocationService.revokeAccessTokensBeforeNow(event.userId());
	}
}
