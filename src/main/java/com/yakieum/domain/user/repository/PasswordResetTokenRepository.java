package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;

/**
 * 1회용 이메일 비밀번호 재설정 토큰 저장소 인터페이스.
 */
public interface PasswordResetTokenRepository {

	/**
	 * 비밀번호 재설정 토큰과 대상 회원 ID를 지정된 TTL로 저장한다.
	 */
	void save(String token, Long userId, Duration ttl);

	/**
	 * 토큰에 매핑된 회원 ID를 원자적으로 조회하고 즉시 삭제하여 1회용 재사용을 차단한다.
	 */
	Optional<Long> consumeUserId(String token);

	/**
	 * 메일 발송 실패 등으로 미전송된 1회용 토큰을 즉시 삭제해 고아 토큰 잔류를 방지한다.
	 */
	void delete(String token);
}
