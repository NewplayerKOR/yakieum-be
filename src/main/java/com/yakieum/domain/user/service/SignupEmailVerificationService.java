package com.yakieum.domain.user.service;

import com.yakieum.domain.user.config.SignupEmailVerificationProperties;
import com.yakieum.domain.user.dto.SignupEmailVerificationConfirmRequest;
import com.yakieum.domain.user.dto.SignupEmailVerificationConfirmResponse;
import com.yakieum.domain.user.dto.SignupEmailVerificationRequest;
import com.yakieum.domain.user.dto.SignupEmailVerificationRequestResponse;
import com.yakieum.domain.user.repository.SignupEmailVerificationRepository;
import com.yakieum.domain.user.repository.SignupEmailVerificationRepository.StoredVerificationCode;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 이메일 회원가입 사전 6자리 인증코드(OTP) 발송·검증과 1회용 인증 완료 토큰({@code verificationToken}) 발급을 처리한다.
 * Redis 쿨다운·일일 발송 상한·오입력 횟수 제한으로 메일 남용과 브루트포스를 차단하며, OTP는 평문 대신 salt 기반 SHA-256 해시로만 저장한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignupEmailVerificationService {

	private static final int CODE_BOUND = 1_000_000;
	private static final int SALT_BYTE_LENGTH = 16;
	private static final int TOKEN_BYTE_LENGTH = 32;
	private static final Duration DAILY_COUNTER_TTL = Duration.ofHours(24);
	private static final ZoneId KST_ZONE = ZoneId.of("Asia/Seoul");
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private final UserRepository userRepository;
	private final SignupEmailVerificationRepository verificationRepository;
	private final SignupVerificationMailSender mailSender;
	private final SignupEmailVerificationProperties properties;

	/**
	 * 미가입 이메일에 대해 재발송 쿨다운과 KST 기준 일일 발송 상한을 검사한 뒤 6자리 OTP를 해시 저장하고 인증 메일을 발송한다.
	 * Redis 저장이나 메일 발송 도중 오류가 발생하면 이미 선점한 쿨다운·일일 카운터·인증코드 키를 보상 롤백해 재시도를 보장한다.
	 *
	 * @param request 인증코드를 수신할 이메일 요청 DTO
	 * @return 정규화된 이메일, 코드 유효 시간(초), 재발송 쿨다운 시간(초)
	 * @throws BusinessException 이미 가입된 이메일({@code USER_EMAIL_DUPLICATED}), 쿨다운·일일 상한 초과({@code AUTH_EMAIL_VERIFICATION_COOLDOWN}),
	 *                           메일 발송 실패({@code AUTH_EMAIL_SEND_FAILED}) 시 발생한다
	 */
	public SignupEmailVerificationRequestResponse requestVerification(SignupEmailVerificationRequest request) {
		String normalizedEmail = normalizeEmail(request.email());

		// 1단계: 이미 가입된 이메일인지 확인해 불필요한 인증 메일 발송을 차단한다.
		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new BusinessException(ErrorCode.USER_EMAIL_DUPLICATED);
		}

		long cooldownSeconds = properties.resolvedResendCooldownSeconds();
		int dailyLimit = properties.resolvedDailySendLimit();
		long codeTtlSeconds = properties.resolvedCodeTtlSeconds();
		String dailyDate = LocalDate.now(KST_ZONE).format(DateTimeFormatter.BASIC_ISO_DATE);

		// 2단계: 쿨다운 키를 원자 선점하고 KST 일자별 발송 상한을 검사한다(초과·오류 시 선점 키 롤백).
		boolean cooldownAcquired = verificationRepository.tryAcquireCooldown(
				normalizedEmail,
				Duration.ofSeconds(cooldownSeconds)
		);
		if (!cooldownAcquired) {
			throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN);
		}

		long dailyCount;
		try {
			dailyCount = verificationRepository.incrementDailyCount(normalizedEmail, dailyDate, DAILY_COUNTER_TTL);
		} catch (RuntimeException ex) {
			deleteCooldownQuietly(normalizedEmail);
			throw ex;
		}

		if (dailyCount > dailyLimit) {
			decrementDailyCountQuietly(normalizedEmail, dailyDate);
			deleteCooldownQuietly(normalizedEmail);
			throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN);
		}

		// 3단계: 6자리 OTP와 16바이트 랜덤 salt를 생성하고 SHA-256 해시만 Redis에 저장한다.
		String code = generateSixDigitCode();
		String salt = generateRandomUrlSafeToken(SALT_BYTE_LENGTH);
		String codeHash = hashCode(salt, code);

		try {
			verificationRepository.saveCode(normalizedEmail, salt, codeHash, Duration.ofSeconds(codeTtlSeconds));
		} catch (RuntimeException ex) {
			decrementDailyCountQuietly(normalizedEmail, dailyDate);
			deleteCooldownQuietly(normalizedEmail);
			throw ex;
		}

		// 4단계: 메일을 발송하며 전송 실패 시 선점했던 Redis 상태를 모두 되돌려 사용자가 즉시 재요청할 수 있게 복구한다.
		try {
			mailSender.sendVerificationCodeMail(normalizedEmail, code, codeTtlSeconds);
		} catch (RuntimeException ex) {
			rollbackFailedSend(normalizedEmail, dailyDate);
			log.error(
					"회원가입 인증 메일 발송에 실패해 Redis 인증코드·쿨다운·일일 카운터를 롤백했습니다. to={}",
					maskEmail(normalizedEmail),
					ex
			);
			throw new BusinessException(ErrorCode.AUTH_EMAIL_SEND_FAILED);
		}

		return new SignupEmailVerificationRequestResponse(normalizedEmail, codeTtlSeconds, cooldownSeconds);
	}

	/**
	 * 제출된 6자리 OTP를 상수 시간 해시 비교로 검증하고, 일치 시 회원가입 API에서 사용할 1회용 {@code verificationToken}을 발급한다.
	 * 최대 오입력 횟수(기본 5회)에 도달하면 기존 OTP 키를 즉시 폐기해 브루트포스를 차단한다.
	 *
	 * @param request 이메일과 사용자가 입력한 6자리 인증코드
	 * @return 정규화된 이메일, 1회용 {@code verificationToken}, 토큰 유효 시간(초)
	 * @throws BusinessException 코드 미존재·만료·불일치({@code AUTH_EMAIL_VERIFICATION_INVALID}) 또는
	 *                           오입력 상한 초과({@code AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED}) 시 발생한다
	 */
	public SignupEmailVerificationConfirmResponse confirmVerification(SignupEmailVerificationConfirmRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		String inputCode = request.code().trim();

		// 1단계: 저장된 OTP 해시 스냅샷을 조회하고 이미 오입력 상한에 도달한 상태인지 먼저 차단한다.
		StoredVerificationCode stored = verificationRepository.findCode(normalizedEmail)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID));

		int maxAttempts = properties.resolvedMaxVerifyAttempts();
		if (stored.attempts() >= maxAttempts) {
			verificationRepository.deleteCode(normalizedEmail);
			throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED);
		}

		// 2단계: 타이밍 공격을 방지하기 위해 MessageDigest.isEqual 상수 시간 비교로 해시 일치 여부를 판별한다.
		String computedHash = hashCode(stored.salt(), inputCode);
		boolean matched = MessageDigest.isEqual(
				stored.codeHash().getBytes(StandardCharsets.UTF_8),
				computedHash.getBytes(StandardCharsets.UTF_8)
		);

		if (!matched) {
			int updatedAttempts = verificationRepository.incrementAttempts(normalizedEmail);
			if (updatedAttempts >= maxAttempts) {
				verificationRepository.deleteCode(normalizedEmail);
				throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED);
			}
			throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
		}

		// 3단계: 검증을 마친 OTP를 즉시 삭제해 재사용을 막고 32바이트 URL-safe 1회용 인증 토큰을 발급·저장한다.
		verificationRepository.deleteCode(normalizedEmail);

		long tokenTtlSeconds = properties.resolvedTokenTtlSeconds();
		String verificationToken = generateRandomUrlSafeToken(TOKEN_BYTE_LENGTH);
		verificationRepository.saveVerificationToken(
				verificationToken,
				normalizedEmail,
				Duration.ofSeconds(tokenTtlSeconds)
		);

		return new SignupEmailVerificationConfirmResponse(normalizedEmail, verificationToken, tokenTtlSeconds);
	}

	/**
	 * 메일 발송 실패 시 선점한 OTP·쿨다운·일일 발송 카운터를 일괄 보상 정리한다.
	 */
	private void rollbackFailedSend(String normalizedEmail, String dailyDate) {
		deleteCodeQuietly(normalizedEmail);
		deleteCooldownQuietly(normalizedEmail);
		decrementDailyCountQuietly(normalizedEmail, dailyDate);
	}

	// 보상 정리 중 발생한 보조 Redis 예외가 원본 발송 오류를 덮어쓰지 않도록 경고 로그만 남기고 흡수한다.
	private void deleteCodeQuietly(String normalizedEmail) {
		try {
			verificationRepository.deleteCode(normalizedEmail);
		} catch (RuntimeException ex) {
			log.warn("미전송 회원가입 인증코드 정리 중 Redis 오류가 발생했습니다: {}", ex.getMessage());
		}
	}

	private void deleteCooldownQuietly(String normalizedEmail) {
		try {
			verificationRepository.deleteCooldown(normalizedEmail);
		} catch (RuntimeException ex) {
			log.warn("회원가입 인증 쿨다운 키 정리 중 Redis 오류가 발생했습니다: {}", ex.getMessage());
		}
	}

	private void decrementDailyCountQuietly(String normalizedEmail, String dailyDate) {
		try {
			verificationRepository.decrementDailyCount(normalizedEmail, dailyDate);
		} catch (RuntimeException ex) {
			log.warn("회원가입 인증 일일 카운터 보정 중 Redis 오류가 발생했습니다: {}", ex.getMessage());
		}
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private String generateSixDigitCode() {
		return String.format(Locale.ROOT, "%06d", SECURE_RANDOM.nextInt(CODE_BOUND));
	}

	private String generateRandomUrlSafeToken(int byteLength) {
		byte[] bytes = new byte[byteLength];
		SECURE_RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	/**
	 * 레인보우 테이블 공격을 막기 위해 코드별 랜덤 salt와 구분자를 결합해 SHA-256 16진수 해시를 계산한다.
	 */
	private String hashCode(String salt, String code) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hashed = digest.digest((salt + ":" + code).getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hashed);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm is not available", ex);
		}
	}

	private String maskEmail(String email) {
		if (email == null || !email.contains("@")) {
			return "***";
		}
		int atIndex = email.indexOf('@');
		if (atIndex <= 2) {
			return "*" + email.substring(atIndex);
		}
		return email.substring(0, 2) + "***" + email.substring(atIndex);
	}
}
