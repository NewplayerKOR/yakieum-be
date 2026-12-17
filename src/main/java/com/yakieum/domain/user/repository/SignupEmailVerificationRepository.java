package com.yakieum.domain.user.repository;

import java.time.Duration;
import java.util.Optional;

/**
 * 이메일 회원가입 사전 6자리 인증코드(OTP), 재발송 쿨다운, 일일 발송 카운터 및 1회용 인증 토큰을 관리하는 저장소 인터페이스다.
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
	 * 1회용 {@code verificationToken}에 바인딩된 정규화 이메일을 키를 삭제하지 않고 사전 조회한다.
	 * 회원가입 시 이메일 중복 검사보다 먼저 토큰 유효성을 확인해 중복 오류 시 1회용 토큰이 낭비되는 것을 막는다.
	 */
	Optional<String> findVerifiedEmail(String token);

	/**
	 * 1회용 {@code verificationToken}에 바인딩된 정규화 이메일을 원자적으로 조회하고 즉시 삭제({@code GETDEL})한다.
	 * 동일 토큰을 이용한 동시 회원가입 경합을 차단하기 위해 실제 가입 직전에 호출한다.
	 */
	Optional<String> consumeVerifiedEmail(String token);

	/**
	 * Redis에 저장된 인증코드 salt·SHA-256 해시 및 누적 오입력 횟수 스냅샷이다.
	 *
	 * @param salt     코드별 랜덤 16바이트 URL-safe salt
	 * @param codeHash {@code salt:code}의 SHA-256 16진수 해시값
	 * @param attempts 현재까지 누적된 오입력 시도 횟수
	 */
	record StoredVerificationCode(
			String salt,
			String codeHash,
			int attempts
	) {
	}
}
