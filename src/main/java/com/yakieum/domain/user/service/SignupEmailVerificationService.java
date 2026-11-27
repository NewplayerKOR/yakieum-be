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
 * 이메일 회원가입 사전 6자리 인증코드(OTP) 발송·검증 및 1회용 인증 토큰 발급 비즈니스 로직을 처리하는 서비스 (SRS.md 5.20절).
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
	 * 미가입 이메일에 대해 60초 쿨다운·일일 10회 상한을 확인한 뒤 6자리 인증코드를 해시 저장하고 메일을 발송한다.
	 */
	public SignupEmailVerificationRequestResponse requestVerification(SignupEmailVerificationRequest request) {
		String normalizedEmail = normalizeEmail(request.email());

		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new BusinessException(ErrorCode.USER_EMAIL_DUPLICATED);
		}

		long cooldownSeconds = properties.resolvedResendCooldownSeconds();
		int dailyLimit = properties.resolvedDailySendLimit();
		long codeTtlSeconds = properties.resolvedCodeTtlSeconds();
		String dailyDate = LocalDate.now(KST_ZONE).format(DateTimeFormatter.BASIC_ISO_DATE);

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
	 * 6자리 인증코드를 상수 시간 해시 비교로 검증하고, 일치 시 1회용 verificationToken(TTL 15분)을 발급한다.
	 */
	public SignupEmailVerificationConfirmResponse confirmVerification(SignupEmailVerificationConfirmRequest request) {
		String normalizedEmail = normalizeEmail(request.email());
		String inputCode = request.code().trim();

		StoredVerificationCode stored = verificationRepository.findCode(normalizedEmail)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID));

		int maxAttempts = properties.resolvedMaxVerifyAttempts();
		if (stored.attempts() >= maxAttempts) {
			verificationRepository.deleteCode(normalizedEmail);
			throw new BusinessException(ErrorCode.AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED);
		}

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

	private void rollbackFailedSend(String normalizedEmail, String dailyDate) {
		deleteCodeQuietly(normalizedEmail);
		deleteCooldownQuietly(normalizedEmail);
		decrementDailyCountQuietly(normalizedEmail, dailyDate);
	}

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
