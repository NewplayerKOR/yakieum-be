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
 * 이메일 기반 비밀번호 찾기(재설정 링크 발송)와 1회용 토큰 검증·비밀번호 변경 비즈니스 로직을 처리한다.
 * 계정 열거 공격 차단, Redis {@code GETDEL} 1회용 토큰 소비, 커밋 이후 기존 세션 일괄 무효화를 보장한다.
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
	 * 비밀번호 재설정 메일 발송을 요청한다.
	 * 이메일 열거 공격(Email Enumeration)을 방지하기 위해 미가입 이메일·소셜 전용 계정·메일 전송 실패 모두
	 * 외부 예외를 노출하지 않고 동일한 정상 응답 흐름을 유지한다.
	 *
	 * @param request 비밀번호 재설정을 요청할 이메일 DTO
	 */
	public void requestPasswordReset(PasswordResetRequest request) {
		String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
		Optional<User> optionalUser = userRepository.findByEmail(normalizedEmail);
		// 계정 존재 여부나 소셜 전용 계정 여부가 응답으로 드러나지 않도록 조용히 반환한다.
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
			// 미전송 1회용 토큰이 Redis에 고아 키로 남지 않도록 즉시 삭제하되, 실패 자체를 외부 응답으로 노출하지 않는다.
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
	 * 1회용 재설정 토큰을 원자적으로 소비하고 새 비밀번호(BCrypt)로 변경한 뒤 기존 세션을 일괄 무효화한다.
	 * 세션 무효화는 {@link RefreshTokenRevokeEvent}를 통해 트랜잭션 커밋 완료({@code AFTER_COMMIT}) 시점에만 실행한다.
	 *
	 * @param request 1회용 재설정 토큰과 새 평문 비밀번호 DTO
	 * @throws BusinessException 토큰 만료·미존재·이미 소비되었거나 대상 계정이 LOCAL이 아닌 경우({@code AUTH_PASSWORD_RESET_TOKEN_INVALID})
	 */
	@Transactional
	public void confirmPasswordReset(PasswordResetConfirmRequest request) {
		String trimmedToken = request.token().trim();
		// GETDEL 원자 소비로 동일 토큰의 재사용과 동시 변경 요청 경합을 차단한다.
		Long userId = passwordResetTokenRepository.consumeUserId(trimmedToken)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID));

		User user = userRepository.findById(userId)
				.filter(found -> found.getAuthProvider() == AuthProvider.LOCAL)
				.orElseThrow(() -> new BusinessException(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID));

		user.updatePasswordHash(passwordEncoder.encode(request.newPassword()));
		applicationEventPublisher.publishEvent(new RefreshTokenRevokeEvent(user.getId()));
	}

	// 토큰 정리 중 발생하는 보조 Redis 오류가 로그 기록 흐름을 방해하지 않도록 흡수한다.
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
