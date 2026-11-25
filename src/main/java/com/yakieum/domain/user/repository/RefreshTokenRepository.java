package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;

/**
 * 회원별 Refresh Token을 관리하는 저장소 인터페이스.
 */
public interface RefreshTokenRepository {

	/**
	 * 회원의 Refresh Token을 지정된 만료 시간(TTL)과 함께 저장한다.
	 */
	void save(Long userId, String refreshToken, Duration ttl);

	/**
	 * 회원 ID로 현재 저장된 Refresh Token을 조회한다.
	 */
	Optional<String> findByUserId(Long userId);

	/**
	 * 회원의 Refresh Token을 즉시 삭제(로그아웃/폐기)한다.
	 */
	void deleteByUserId(Long userId);
}
