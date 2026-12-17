package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;

/**
 * 이메일 비밀번호 재설정용 1회용 토큰을 관리하는 저장소 인터페이스다.
 * 토큰 조회와 삭제를 원자적으로 결합해 재전송이나 동시 요청에 의한 중복 소비를 차단한다.
 */
public interface PasswordResetTokenRepository {

	/**
	 * 비밀번호 재설정 토큰과 대상 회원 ID를 지정된 TTL로 저장한다.
	 *
	 * @param token  URL-safe 1회용 재설정 토큰
	 * @param userId 대상 회원 ID
	 * @param ttl    토큰 만료 시간
	 */
	void save(String token, Long userId, Duration ttl);

	/**
	 * 토큰에 매핑된 회원 ID를 원자적으로 조회하고 즉시 삭제해 1회용 재사용을 차단한다.
	 *
	 * @param token 클라이언트가 제출한 비밀번호 재설정 토큰
	 * @return 유효한 토큰이면 대상 회원 ID, 만료·미존재·이미 소비된 토큰이면 빈 {@link Optional}
	 */
	Optional<Long> consumeUserId(String token);

	/**
	 * 메일 발송 실패 등으로 미전송된 1회용 토큰을 즉시 삭제해 고아 토큰 잔류를 방지한다.
	 *
	 * @param token 정리할 미전송 재설정 토큰
	 */
	void delete(String token);
}
