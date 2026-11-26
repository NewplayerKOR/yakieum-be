package com.yakieum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PasswordResetService 단위 테스트 (계정 열거 방지, 1회용 토큰 소비·재사용 차단, RefreshTokenRevokeEvent 발행).
 */
@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

	@Mock
	private UserRepository userRepository;

	@Mock
	private PasswordResetTokenRepository tokenRepository;

	@Mock
	private PasswordResetMailSender mailSender;

	@Mock
	private ApplicationEventPublisher eventPublisher;

	private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
	private PasswordResetService passwordResetService;

	@BeforeEach
	void setUp() {
		PasswordResetProperties properties = new PasswordResetProperties(
				false,
				15L,
				"http://localhost:5173/reset-password",
				"no-reply@yakieum.com",
				"약이음"
		);
		this.passwordResetService = new PasswordResetService(
				userRepository,
				tokenRepository,
				mailSender,
				properties,
				passwordEncoder,
				eventPublisher
		);
	}

	@Test
	@DisplayName("미가입 이메일 요청 시 예외 없이 종료하고 토큰 저장 및 메일 발송을 수행하지 않는다")
	void requestPasswordResetIgnoresUnknownEmail() {
		when(userRepository.findByEmail("unknown@example.com")).thenReturn(Optional.empty());

		passwordResetService.requestPasswordReset(new PasswordResetRequest("Unknown@Example.com"));

		verify(tokenRepository, never()).save(anyString(), anyLong(), any(Duration.class));
		verify(mailSender, never()).sendPasswordResetMail(anyString(), anyString(), anyString(), anyLong());
	}

	@Test
	@DisplayName("소셜 전용 계정 요청 시 예외 없이 종료하고 토큰 저장 및 메일 발송을 수행하지 않는다")
	void requestPasswordResetIgnoresSocialAccount() {
		User kakaoUser = User.builder()
				.email("kakao@example.com")
				.name("카카오회원")
				.authProvider(AuthProvider.KAKAO)
				.providerId("kakao-123")
				.build();
		ReflectionTestUtils.setField(kakaoUser, "id", 10L);
		when(userRepository.findByEmail("kakao@example.com")).thenReturn(Optional.of(kakaoUser));

		passwordResetService.requestPasswordReset(new PasswordResetRequest("kakao@example.com"));

		verify(tokenRepository, never()).save(anyString(), anyLong(), any(Duration.class));
		verify(mailSender, never()).sendPasswordResetMail(anyString(), anyString(), anyString(), anyLong());
	}

	@Test
	@DisplayName("LOCAL 회원 요청 시 SecureRandom 토큰을 TTL 15분으로 저장하고 메일을 발송한다")
	void requestPasswordResetIssuesTokenForLocalUser() {
		User localUser = User.builder()
				.email("local@example.com")
				.passwordHash(passwordEncoder.encode("OldPassword!123"))
				.name("로컬회원")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(localUser, "id", 20L);
		when(userRepository.findByEmail("local@example.com")).thenReturn(Optional.of(localUser));

		passwordResetService.requestPasswordReset(new PasswordResetRequest("  LOCAL@example.com "));

		ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
		verify(tokenRepository).save(tokenCaptor.capture(), eq(20L), eq(Duration.ofMinutes(15)));
		String issuedToken = tokenCaptor.getValue();
		assertThat(issuedToken).isNotBlank().hasSizeGreaterThanOrEqualTo(32);
		verify(mailSender).sendPasswordResetMail("local@example.com", "로컬회원", issuedToken, 15L);
	}

	@Test
	@DisplayName("SMTP 메일 발송 실패 시 발급된 Redis 고아 토큰을 즉시 삭제하고 계정 열거 방지를 위해 예외 없이 종료한다")
	void requestPasswordResetDeletesOrphanTokenWhenMailSendingFails() {
		User localUser = User.builder()
				.email("smtp-fail@example.com")
				.passwordHash(passwordEncoder.encode("OldPassword!123"))
				.name("메일실패회원")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(localUser, "id", 21L);
		when(userRepository.findByEmail("smtp-fail@example.com")).thenReturn(Optional.of(localUser));
		doThrow(new RuntimeException("SMTP connection timeout"))
				.when(mailSender).sendPasswordResetMail(eq("smtp-fail@example.com"), eq("메일실패회원"), anyString(), eq(15L));

		passwordResetService.requestPasswordReset(new PasswordResetRequest("smtp-fail@example.com"));

		ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
		verify(tokenRepository).save(tokenCaptor.capture(), eq(21L), eq(Duration.ofMinutes(15)));
		verify(tokenRepository).delete(tokenCaptor.getValue());
	}

	@Test
	@DisplayName("SMTP 발송 실패 후 고아 토큰 정리 중 추가 오류가 발생해도 외부 응답 계약(예외 미전파)을 유지한다")
	void requestPasswordResetAbsorbsSecondaryDeleteFailureOnMailFailure() {
		User localUser = User.builder()
				.email("smtp-fail2@example.com")
				.passwordHash(passwordEncoder.encode("OldPassword!123"))
				.name("메일실패회원2")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(localUser, "id", 22L);
		when(userRepository.findByEmail("smtp-fail2@example.com")).thenReturn(Optional.of(localUser));
		doThrow(new RuntimeException("SMTP failure"))
				.when(mailSender).sendPasswordResetMail(anyString(), anyString(), anyString(), anyLong());
		doThrow(new RuntimeException("Redis down")).when(tokenRepository).delete(anyString());

		passwordResetService.requestPasswordReset(new PasswordResetRequest("smtp-fail2@example.com"));

		verify(tokenRepository).delete(anyString());
	}

	@Test
	@DisplayName("유효한 토큰으로 비밀번호 재설정 확정 시 해시 갱신 및 RefreshTokenRevokeEvent를 발행한다")
	void confirmPasswordResetUpdatesPasswordAndRevokesTokens() {
		User localUser = User.builder()
				.email("local@example.com")
				.passwordHash(passwordEncoder.encode("OldPassword!123"))
				.name("로컬회원")
				.authProvider(AuthProvider.LOCAL)
				.build();
		ReflectionTestUtils.setField(localUser, "id", 20L);

		when(tokenRepository.consumeUserId("valid-token")).thenReturn(Optional.of(20L));
		when(userRepository.findById(20L)).thenReturn(Optional.of(localUser));

		passwordResetService.confirmPasswordReset(
				new PasswordResetConfirmRequest("valid-token", "NewStrongPassword!456")
		);

		assertThat(passwordEncoder.matches("NewStrongPassword!456", localUser.getPasswordHash())).isTrue();
		ArgumentCaptor<RefreshTokenRevokeEvent> eventCaptor = ArgumentCaptor.forClass(RefreshTokenRevokeEvent.class);
		verify(eventPublisher).publishEvent(eventCaptor.capture());
		assertThat(eventCaptor.getValue().userId()).isEqualTo(20L);
	}

	@Test
	@DisplayName("미존재·만료·기사용 토큰으로 확정 시도 시 400 AUTH_PASSWORD_RESET_TOKEN_INVALID를 반환한다")
	void confirmPasswordResetRejectsInvalidOrReusedToken() {
		when(tokenRepository.consumeUserId("expired-token")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> passwordResetService.confirmPasswordReset(
				new PasswordResetConfirmRequest("expired-token", "NewStrongPassword!456")
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_PASSWORD_RESET_TOKEN_INVALID);

		verify(eventPublisher, never()).publishEvent(any());
	}
}
