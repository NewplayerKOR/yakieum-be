package com.phillog.domain.user.event;

import com.phillog.domain.user.repository.RefreshTokenRepository;
import com.phillog.global.security.TokenRevocationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 도메인 트랜잭션 커밋 완료(AFTER_COMMIT) 이후에만 Redis Refresh Token 삭제 및
 * 기존 Access Token 즉시 무효화(user:token-valid-after:{userId})를 수행하는 이벤트 리스너.
 * DB 롤백 시 토큰 선삭제·오차단 불일치를 차단한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshTokenEventListener {

	private final RefreshTokenRepository refreshTokenRepository;
	private final TokenRevocationService tokenRevocationService;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onRefreshTokenRevoke(RefreshTokenRevokeEvent event) {
		if (event == null || event.userId() == null) {
			return;
		}
		try {
			refreshTokenRepository.deleteByUserId(event.userId());
		} catch (RuntimeException e) {
			log.error("트랜잭션 커밋 후 Redis Refresh Token 폐기에 실패했습니다(userId={}): {}",
					event.userId(), e.getMessage(), e);
		}
		tokenRevocationService.revokeAccessTokensBeforeNow(event.userId());
	}
}
