package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;

/**
 * 이메일 회원가입 사전 6자리 인증코드(OTP), 쿨다운, 일일 발송 카운터 및 1회용 인증 토큰 저장소 인터페이스 (SRS.md 5.20절).
 */
public interface SignupEmailVerificationRepository {

	/**
	 * 동일 이메일 재발송 쿨다운 키를 원자적으로 선점한다. 이미 쿨다운 중이면 false를 반환한다.
	 */
	boolean tryAcquireCooldown(String normalizedEmail, Duration ttl);

	/**
	 * 발송 실패·롤백 시 이메일 재발송 쿨다운 키를 즉시 삭제한다.
	 */
	void deleteCooldown(String normalizedEmail);

	/**
	 * 동일 이메일의 일일(yyyyMMdd) 발송 횟수를 1 증가시키고 누적 횟수를 반환한다.
	 */
	long incrementDailyCount(String normalizedEmail, String yyyymmdd, Duration ttl);

	/**
	 * 발송 실패·상한 초과 롤백 시 동일 이메일의 일일 발송 횟수를 1 감소시킨다.
	 */
	void decrementDailyCount(String normalizedEmail, String yyyymmdd);

	/**
	 * 6자리 인증코드의 랜덤 salt, SHA-256 해시 및 초기 오입력 횟수(0)를 지정된 TTL로 저장한다.
	 */
	void saveCode(String normalizedEmail, String salt, String codeHash, Duration ttl);

	/**
	 * 저장된 인증코드 해시와 누적 오입력 횟수를 조회한다.
	 */
	Optional<StoredVerificationCode> findCode(String normalizedEmail);

	/**
	 * 인증코드 오입력 횟수를 원자적으로 1 증가시키고 갱신된 누적 횟수를 반환한다.
	 */
	int incrementAttempts(String normalizedEmail);

	/**
	 * 인증 성공·5회 오입력 폐기·발송 실패 롤백 시 인증코드 키를 즉시 삭제한다.
	 */
	void deleteCode(String normalizedEmail);

	/**
	 * 인증 완료 후 발급한 1회용 verificationToken과 정규화 이메일을 지정된 TTL로 저장한다.
	 */
	void saveVerificationToken(String token, String normalizedEmail, Duration ttl);

	/**
	 * 1회용 verificationToken에 바인딩된 정규화 이메일을 소비하지 않고 사전 조회한다.
	 */
	Optional<String> findVerifiedEmail(String token);

	/**
	 * 1회용 verificationToken에 바인딩된 정규화 이메일을 원자적으로 조회하고 즉시 삭제(GETDEL)한다.
	 */
	Optional<String> consumeVerifiedEmail(String token);

	/**
	 * Redis에 저장된 인증코드 해시 및 시도 횟수 스냅샷.
	 */
	record StoredVerificationCode(
			String salt,
			String codeHash,
			int attempts
	) {
	}
}
