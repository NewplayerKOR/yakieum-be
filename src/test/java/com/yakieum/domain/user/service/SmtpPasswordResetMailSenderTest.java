package com.yakieum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.user.config.PasswordResetProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * SmtpPasswordResetMailSender 단위 테스트 (약이음 브랜드 메일 제목·본문·기본 발신자 검증).
 */
@ExtendWith(MockitoExtension.class)
class SmtpPasswordResetMailSenderTest {

	@Mock
	private ObjectProvider<JavaMailSender> mailSenderProvider;

	@Mock
	private JavaMailSender javaMailSender;

	@Test
	@DisplayName("SMTP 발송 시 약이음 브랜드 제목([약이음] 비밀번호 재설정 안내), 본문(약이음(yakieum)) 및 기본 발신자(no-reply@yakieum.com)를 구성한다")
	void sendPasswordResetMailBuildsYakieumBrandedMessage() {
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		PasswordResetProperties properties = new PasswordResetProperties(
				true,
				15L,
				"https://yakieum.ttagyulab.com/reset-password",
				null
		);
		SmtpPasswordResetMailSender sender = new SmtpPasswordResetMailSender(mailSenderProvider, properties);

		sender.sendPasswordResetMail("user@yakieum.com", "홍길동", "reset-token-123", 15L);

		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(javaMailSender).send(captor.capture());

		SimpleMailMessage sent = captor.getValue();
		assertThat(sent.getFrom()).isEqualTo("no-reply@yakieum.com");
		assertThat(sent.getTo()).containsExactly("user@yakieum.com");
		assertThat(sent.getSubject()).isEqualTo("[약이음] 비밀번호 재설정 안내");
		assertThat(sent.getText())
				.contains("홍길동님, 안녕하세요.")
				.contains("약이음(yakieum) 비밀번호를 재설정할 수 있습니다.")
				.contains("https://yakieum.ttagyulab.com/reset-password?token=reset-token-123")
				.contains("15분간 유효");
	}

	@Test
	@DisplayName("사용자 이름이 공백이면 기본 호칭(회원)으로 본문을 구성하고 JavaMailSender 미구성 시 예외를 발생시킨다")
	void sendPasswordResetMailHandlesBlankNameAndMissingMailSender() {
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		PasswordResetProperties properties = new PasswordResetProperties(
				true,
				15L,
				"http://localhost:3000/auth/password-reset",
				"no-reply@yakieum.com"
		);
		SmtpPasswordResetMailSender sender = new SmtpPasswordResetMailSender(mailSenderProvider, properties);

		sender.sendPasswordResetMail("blank@yakieum.com", "   ", "tok-99", 15L);

		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(javaMailSender).send(captor.capture());
		assertThat(captor.getValue().getText()).startsWith("회원님, 안녕하세요.");

		when(mailSenderProvider.getIfAvailable()).thenReturn(null);
		assertThatThrownBy(() -> sender.sendPasswordResetMail("blank@yakieum.com", "홍길동", "tok-99", 15L))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("JavaMailSender");
	}
}
