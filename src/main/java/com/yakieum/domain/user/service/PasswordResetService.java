package com.yakieum.domain.user.service;

import com.yakieum.domain.user.config.PasswordResetProperties;
import com.yakieum.domain.user.dto.PasswordResetConfirmRequest;
import com.yakieum.domain.user.dto.PasswordResetRequest;
import com.yakieum.domain.user.entity.AuthProvider;
import com.yakieum.domain.user.entity.User;
import com.yakieum.domain.user.event.RefreshTokenRevokeEvent;
import com.yakieum.domain.user.repository.PasswordResetTokenRepository;
import com.yakieum.domain.user.repository.UserRepository;
import com.yakieum.global.error.BusinessException;
import com.yakieum.global.error.ErrorCode;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이메일 기반 비밀번호 찾기·재설정 비즈니스 로직을 처리하는 서비스 (SRS.md 5.14, 5.19절, API_SPEC.md 14.2~14.3절).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PasswordResetService {

	private static final int TOKEN_BYTE_LENGTH = 32;
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private final UserRepository userRepository;
	private final PasswordResetTokenRepository passwordResetTokenRepository;
	private final PasswordResetMailSender passwordResetMailSender;
	private final PasswordResetProperties passwordResetProperties;
	private final PasswordEncoder passwordEncoder;
	private final ApplicationEventPublisher applicationEventPublisher;

	/**
	 * 비밀번호 재설정 요청을 처리한다.
	 * 계정 열거 공격 방지를 위해 미가입 이메일이나 소셜 전용 계정이더라도 예외를 발생시키지 않고 동일 200 응답 흐름을 유지한다.
	 */
	public void requestPasswordReset(PasswordResetRequest request) {
		String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
		Optional<User> optionalUser = userRepository.findByEmail(normalizedEmail);
		if (optionalUser.isEmpty()) {
			return;
		}
		User user = optionalUser.get();
		if (user.getAuthProvider() != AuthProvider.LOCAL) {
			return;
		}

		long ttlMinutes = passwordResetProperties.resolvedTokenTtlMinutes();
		String resetToken = generateResetToken();
		passwordResetTokenRepository.save(resetToken, user.getId(), Duration.ofMinutes(ttlMinutes));
		try {
			passwordResetMailSender.sendPasswordResetMail(user.getEmail(), user.getName(), resetToken, ttlMinutes);
		} catch (RuntimeException ex) {
			deleteTokenQuietly(resetToken);
			log.error(
					"비밀번호 재설정 메일 발송에 실패해 미전송 1회용 토큰을 정리했습니다. userId={}, email={}",
					user.getId(),
					maskEmail(user.getEmail()),
					ex
			);
		}
	}

	/**
	 * 1회용 토큰을 원자적으로 소비하고 새 비밀번호로 변경한 뒤 기존 Refresh/Access Token을 즉시 무효화한다.
	 */
	@Transactional
	public void confirmPasswordReset(PasswordResetConfirmRequest request) {
		String trimmedToken = request.token().trim();
		Long userId = passwordResetTokenRepository.consumeUserId(trimmedToken)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID));

		User user = userRepository.findById(userId)
				.filter(found -> found.getAuthProvider() == AuthProvider.LOCAL)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID));

		user.updatePasswordHash(passwordEncoder.encode(request.newPassword()));
		applicationEventPublisher.publishEvent(new RefreshTokenRevokeEvent(user.getId()));
	}

	private void deleteTokenQuietly(String token) {
		try {
			passwordResetTokenRepository.delete(token);
		} catch (RuntimeException ex) {
			log.warn("미전송 비밀번호 재설정 토큰 정리 중 Redis 오류가 발생했습니다: {}", ex.getMessage());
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

	private String generateResetToken() {
		byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
		SECURE_RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
}
