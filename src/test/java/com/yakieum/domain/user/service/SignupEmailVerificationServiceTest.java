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
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * SignupEmailVerificationService 단위 테스트
 * (기가입 409 차단, 쿨다운·일일 상한 429, salt+SHA-256 해시 저장, SMTP 실패 롤백 502, 5회 오입력 폐기, 1회용 토큰 발급 검증).
 */
@ExtendWith(MockitoExtension.class)
class SignupEmailVerificationServiceTest {

	@Mock
	private UserRepository userRepository;

	@Mock
	private SignupEmailVerificationRepository verificationRepository;

	@Mock
	private SignupVerificationMailSender mailSender;

	private SignupEmailVerificationService service;

	@BeforeEach
	void setUp() {
		SignupEmailVerificationProperties properties = new SignupEmailVerificationProperties(
				true,
				false,
				300L,
				900L,
				60L,
				5,
				10,
				"no-reply@yakieum.com",
				"약이음"
		);
		this.service = new SignupEmailVerificationService(
				userRepository,
				verificationRepository,
				mailSender,
				properties
		);
	}

	@Test
	@DisplayName("이미 가입된 이메일로 인증코드를 요청하면 409 USER_EMAIL_DUPLICATED를 반환하고 메일을 발송하지 않는다")
	void requestVerificationRejectsAlreadyRegisteredEmail() {
		when(userRepository.existsByEmail("dup@yakieum.com")).thenReturn(true);

		assertThatThrownBy(() -> service.requestVerification(new SignupEmailVerificationRequest("  DUP@Yakieum.com ")))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.USER_EMAIL_DUPLICATED);

		verify(verificationRepository, never()).tryAcquireCooldown(anyString(), any());
		verify(mailSender, never()).sendVerificationCodeMail(anyString(), anyString(), anyLong());
	}

	@Test
	@DisplayName("60초 쿨다운이 활성 상태이면 429 AUTH_EMAIL_VERIFICATION_COOLDOWN을 반환하고 메일을 발송하지 않는다")
	void requestVerificationRejectsDuringCooldown() {
		when(userRepository.existsByEmail("cool@yakieum.com")).thenReturn(false);
		when(verificationRepository.tryAcquireCooldown("cool@yakieum.com", Duration.ofSeconds(60)))
				.thenReturn(false);

		assertThatThrownBy(() -> service.requestVerification(new SignupEmailVerificationRequest("cool@yakieum.com")))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN);

		verify(verificationRepository, never()).incrementDailyCount(anyString(), anyString(), any());
		verify(mailSender, never()).sendVerificationCodeMail(anyString(), anyString(), anyLong());
	}

	@Test
	@DisplayName("일일 10회 발송 상한을 초과하면 카운터와 쿨다운을 롤백하고 429 AUTH_EMAIL_VERIFICATION_COOLDOWN을 반환한다")
	void requestVerificationRejectsWhenDailyLimitExceeded() {
		when(userRepository.existsByEmail("daily@yakieum.com")).thenReturn(false);
		when(verificationRepository.tryAcquireCooldown("daily@yakieum.com", Duration.ofSeconds(60)))
				.thenReturn(true);
		when(verificationRepository.incrementDailyCount(eq("daily@yakieum.com"), anyString(), eq(Duration.ofHours(24))))
				.thenReturn(11L);

		assertThatThrownBy(() -> service.requestVerification(new SignupEmailVerificationRequest("daily@yakieum.com")))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_EMAIL_VERIFICATION_COOLDOWN);

		verify(verificationRepository).decrementDailyCount(eq("daily@yakieum.com"), anyString());
		verify(verificationRepository).deleteCooldown("daily@yakieum.com");
		verify(mailSender, never()).sendVerificationCodeMail(anyString(), anyString(), anyLong());
	}

	@Test
	@DisplayName("미가입 이메일 요청 시 6자리 숫자를 생성해 salt+SHA-256 해시로 Redis에 저장하고 메일을 발송한다")
	void requestVerificationSavesSaltedHashAndSendsMail() throws Exception {
		when(userRepository.existsByEmail("new@yakieum.com")).thenReturn(false);
		when(verificationRepository.tryAcquireCooldown("new@yakieum.com", Duration.ofSeconds(60)))
				.thenReturn(true);
		when(verificationRepository.incrementDailyCount(eq("new@yakieum.com"), anyString(), eq(Duration.ofHours(24))))
				.thenReturn(1L);

		SignupEmailVerificationRequestResponse response =
				service.requestVerification(new SignupEmailVerificationRequest("  NEW@Yakieum.com "));

		assertThat(response.email()).isEqualTo("new@yakieum.com");
		assertThat(response.expiresInSeconds()).isEqualTo(300L);
		assertThat(response.resendCooldownSeconds()).isEqualTo(60L);

		ArgumentCaptor<String> saltCaptor = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<String> hashCaptor = ArgumentCaptor.forClass(String.class);
		verify(verificationRepository).saveCode(
				eq("new@yakieum.com"),
				saltCaptor.capture(),
				hashCaptor.capture(),
				eq(Duration.ofSeconds(300))
		);

		ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
		verify(mailSender).sendVerificationCodeMail(eq("new@yakieum.com"), codeCaptor.capture(), eq(300L));

		String sentCode = codeCaptor.getValue();
		assertThat(sentCode).matches("^[0-9]{6}$");
		assertThat(hashCaptor.getValue())
				.doesNotContain(sentCode)
				.isEqualTo(sha256Hex(saltCaptor.getValue() + ":" + sentCode));
	}

	@Test
	@DisplayName("SMTP 발송 실패 시 코드·쿨다운·일일 카운터를 즉시 롤백하고 502 AUTH_EMAIL_SEND_FAILED를 반환한다")
	void requestVerificationRollsBackRedisStateWhenMailFails() {
		when(userRepository.existsByEmail("fail@yakieum.com")).thenReturn(false);
		when(verificationRepository.tryAcquireCooldown("fail@yakieum.com", Duration.ofSeconds(60)))
				.thenReturn(true);
		when(verificationRepository.incrementDailyCount(eq("fail@yakieum.com"), anyString(), eq(Duration.ofHours(24))))
				.thenReturn(1L);
		doThrow(new RuntimeException("SMTP failure"))
				.when(mailSender).sendVerificationCodeMail(eq("fail@yakieum.com"), anyString(), eq(300L));
		doThrow(new RuntimeException("Secondary Redis error"))
				.when(verificationRepository).decrementDailyCount(eq("fail@yakieum.com"), anyString());

		assertThatThrownBy(() -> service.requestVerification(new SignupEmailVerificationRequest("fail@yakieum.com")))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_EMAIL_SEND_FAILED);

		verify(verificationRepository).deleteCode("fail@yakieum.com");
		verify(verificationRepository).deleteCooldown("fail@yakieum.com");
		verify(verificationRepository).decrementDailyCount(eq("fail@yakieum.com"), anyString());
	}

	@Test
	@DisplayName("만료 또는 미발급 코드로 확인 시 400 AUTH_EMAIL_VERIFICATION_INVALID를 반환한다")
	void confirmVerificationRejectsMissingCode() {
		when(verificationRepository.findCode("missing@yakieum.com")).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.confirmVerification(
				new SignupEmailVerificationConfirmRequest("missing@yakieum.com", "123456")
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
	}

	@Test
	@DisplayName("인증코드 불일치 시 4회까지는 AUTH_EMAIL_VERIFICATION_INVALID, 5회 도달 시 코드 폐기 후 ATTEMPTS_EXCEEDED를 반환한다")
	void confirmVerificationIncrementsAttemptsAndInvalidatesOnFifthFailure() throws Exception {
		String salt = "test-salt";
		String hash = sha256Hex(salt + ":654321");
		when(verificationRepository.findCode("retry@yakieum.com"))
				.thenReturn(Optional.of(new StoredVerificationCode(salt, hash, 3)));
		when(verificationRepository.incrementAttempts("retry@yakieum.com")).thenReturn(4, 5);

		// 4회차 오입력 -> 코드 유지 + 400 AUTH_EMAIL_VERIFICATION_INVALID
		assertThatThrownBy(() -> service.confirmVerification(
				new SignupEmailVerificationConfirmRequest("retry@yakieum.com", "000000")
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_EMAIL_VERIFICATION_INVALID);
		verify(verificationRepository, never()).deleteCode("retry@yakieum.com");

		// 5회차 오입력 -> 코드 즉시 폐기 + 400 AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED
		assertThatThrownBy(() -> service.confirmVerification(
				new SignupEmailVerificationConfirmRequest("retry@yakieum.com", "000000")
		))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.AUTH_EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED);
		verify(verificationRepository).deleteCode("retry@yakieum.com");
	}

	@Test
	@DisplayName("인증코드가 일치하면 코드 키를 삭제하고 1회용 verificationToken(TTL 15분)을 발급해 저장한다")
	void confirmVerificationIssuesOneTimeTokenOnMatch() throws Exception {
		String salt = "valid-salt";
		String hash = sha256Hex(salt + ":482913");
		when(verificationRepository.findCode("ok@yakieum.com"))
				.thenReturn(Optional.of(new StoredVerificationCode(salt, hash, 1)));

		SignupEmailVerificationConfirmResponse response = service.confirmVerification(
				new SignupEmailVerificationConfirmRequest(" OK@Yakieum.com ", "482913")
		);

		assertThat(response.email()).isEqualTo("ok@yakieum.com");
		assertThat(response.verificationToken()).isNotBlank().hasSizeGreaterThanOrEqualTo(32);
		assertThat(response.expiresInSeconds()).isEqualTo(900L);

		verify(verificationRepository).deleteCode("ok@yakieum.com");
		verify(verificationRepository).saveVerificationToken(
				response.verificationToken(),
				"ok@yakieum.com",
				Duration.ofSeconds(900)
		);
	}

	private String sha256Hex(String input) throws Exception {
		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		return HexFormat.of().formatHex(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
	}
}
