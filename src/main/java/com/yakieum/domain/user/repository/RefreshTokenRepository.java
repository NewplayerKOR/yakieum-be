package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;

/**
 * 회원별 활성 Refresh Token을 관리하는 저장소 인터페이스다.
 * 회원 1명당 최신 Refresh Token 1건을 유지하며, 토큰 회전(Refresh Token Rotation) 시 기존 값을 덮어써 이전 토큰 재사용을 차단한다.
 */
public interface RefreshTokenRepository {

	/**
	 * 회원의 Refresh Token을 지정된 만료 시간(TTL)과 함께 저장하거나 최신 토큰으로 덮어쓴다.
	 *
	 * @param userId       대상 회원 ID
	 * @param refreshToken 저장할 Refresh Token 문자열
	 * @param ttl          토큰 만료 시간
	 */
	void save(Long userId, String refreshToken, Duration ttl);

	/**
	 * 회원 ID에 현재 저장된 활성 Refresh Token을 조회한다.
	 *
	 * @param userId 대상 회원 ID
	 * @return 저장된 Refresh Token(만료·폐기된 경우 빈 {@link Optional})
	 */
	Optional<String> findByUserId(Long userId);

	/**
	 * 로그아웃·비밀번호 변경·회원탈퇴·토큰 재사용 탐지 시 회원의 Refresh Token을 즉시 삭제한다.
	 *
	 * @param userId 대상 회원 ID
	 */
	void deleteByUserId(Long userId);
}
