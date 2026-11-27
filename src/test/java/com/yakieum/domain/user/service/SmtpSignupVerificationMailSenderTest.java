package com.yakieum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.user.config.SignupEmailVerificationProperties;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * SmtpSignupVerificationMailSender 및 MockSignupVerificationMailSender 단위 테스트
 * (UTF-8 HTML+Plain-Text 멀티파트, 표시명, HTML 이스케이프, 기동 Fail-Fast 검증).
 */
@ExtendWith(MockitoExtension.class)
class SmtpSignupVerificationMailSenderTest {

	@Mock
	private ObjectProvider<JavaMailSender> mailSenderProvider;

	@Mock
	private JavaMailSender javaMailSender;

	@Test
	@DisplayName("SMTP 발송 시 UTF-8 HTML+Plain-Text 멀티파트, 발신자 표시명(약이음), 6자리 인증코드 및 유효시간을 구성한다")
	void sendVerificationCodeMailBuildsMultipartHtmlAndTextMessage() throws Exception {
		JavaMailSenderImpl mimeFactory = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		when(javaMailSender.createMimeMessage()).thenReturn(mimeFactory.createMimeMessage());

		SignupEmailVerificationProperties properties = new SignupEmailVerificationProperties(
				true, true, 300L, 900L, 60L, 5, 10, null, null
		);
		SmtpSignupVerificationMailSender sender = new SmtpSignupVerificationMailSender(mailSenderProvider, properties);

		sender.sendVerificationCodeMail("user@yakieum.com", "482913", 300L);

		ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
		verify(javaMailSender).send(captor.capture());

		MimeMessage sent = captor.getValue();
		sent.saveChanges();
		InternetAddress from = (InternetAddress) sent.getFrom()[0];
		assertThat(from.getAddress()).isEqualTo("no-reply@yakieum.com");
		assertThat(from.getPersonal()).isEqualTo("약이음");
		assertThat(sent.getAllRecipients()).hasSize(1);
		assertThat(((InternetAddress) sent.getAllRecipients()[0]).getAddress()).isEqualTo("user@yakieum.com");
		assertThat(sent.getSubject()).isEqualTo("[약이음] 회원가입 이메일 인증코드 안내");

		String plainText = extractPartText(sent.getContent(), "text/plain");
		String htmlText = extractPartText(sent.getContent(), "text/html");

		assertThat(plainText)
				.contains("약이음(yakieum)")
				.contains("482913")
				.contains("5분간 유효")
				.contains("5회 이상 오입력");
		assertThat(htmlText)
				.contains("약이음 (yakieum) 이메일 인증")
				.contains("482913")
				.contains("5분간")
				.contains("5회 이상 오입력");
	}

	@Test
	@DisplayName("HTML 본문 삽입 값은 HtmlUtils.htmlEscape로 이스케이프되며 분 단위 외 TTL은 초 단위로 표기한다")
	void sendVerificationCodeMailEscapesHtmlAndFormatsNonMinuteTtl() throws Exception {
		JavaMailSenderImpl mimeFactory = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		when(javaMailSender.createMimeMessage()).thenAnswer(inv -> mimeFactory.createMimeMessage());

		SignupEmailVerificationProperties properties = new SignupEmailVerificationProperties(
				true, true, 90L, 900L, 60L, 5, 10, "yakieum@mailsender.ttagyulab.com", "약이음 알림"
		);
		SmtpSignupVerificationMailSender sender = new SmtpSignupVerificationMailSender(mailSenderProvider, properties);

		sender.sendVerificationCodeMail("a@yakieum.com", "<script>123456</script>", 90L);
		sender.sendVerificationCodeMail("user@yakieum.com", "001234", 300L);

		ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
		verify(javaMailSender, times(2)).send(captor.capture());

		MimeMessage xssMessage = captor.getAllValues().get(0);
		xssMessage.saveChanges();
		InternetAddress from = (InternetAddress) xssMessage.getFrom()[0];
		assertThat(from.getAddress()).isEqualTo("yakieum@mailsender.ttagyulab.com");
		assertThat(from.getPersonal()).isEqualTo("약이음 알림");
		String xssHtml = extractPartText(xssMessage.getContent(), "text/html");
		assertThat(xssHtml)
				.contains("&lt;script&gt;123456&lt;/script&gt;")
				.doesNotContain("<script>")
				.contains("90초간");
	}

	@Test
	@DisplayName("기동 시점 validateConfiguration은 JavaMailSender·호스트·발신 주소 누락 시 Fail-Fast 예외를 던진다")
	void validateConfigurationFailsFastOnInvalidSetup() {
		SignupEmailVerificationProperties validProps = new SignupEmailVerificationProperties(
				true, true, 300L, 900L, 60L, 5, 10, "no-reply@ttagyulab.com", "약이음"
		);
		SmtpSignupVerificationMailSender sender = new SmtpSignupVerificationMailSender(mailSenderProvider, validProps);

		when(mailSenderProvider.getIfAvailable()).thenReturn(null);
		assertThatThrownBy(sender::validateConfiguration)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("JavaMailSender");

		JavaMailSenderImpl hostMissing = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(hostMissing);
		assertThatThrownBy(sender::validateConfiguration)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("host");

		JavaMailSenderImpl validImpl = new JavaMailSenderImpl();
		validImpl.setHost("smtp.resend.com");
		when(mailSenderProvider.getIfAvailable()).thenReturn(validImpl);
		SignupEmailVerificationProperties invalidFromProps = new SignupEmailVerificationProperties(
				true, true, 300L, 900L, 60L, 5, 10, "invalid-email", "약이음"
		);
		SmtpSignupVerificationMailSender invalidFromSender = new SmtpSignupVerificationMailSender(
				mailSenderProvider,
				invalidFromProps
		);
		assertThatThrownBy(invalidFromSender::validateConfiguration)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("mailFrom");

		assertThatCode(sender::validateConfiguration).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("SMTP 전송 중 MailException 발생 시 예외를 상위로 전파하고 JavaMailSender 누락 시 IllegalStateException을 던진다")
	void sendVerificationCodeMailPropagatesMailExceptionAndHandlesMissingSender() {
		JavaMailSenderImpl mimeFactory = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		when(javaMailSender.createMimeMessage()).thenReturn(mimeFactory.createMimeMessage());
		doThrow(new MailSendException("SMTP timeout")).when(javaMailSender).send(any(MimeMessage.class));

		SignupEmailVerificationProperties properties = new SignupEmailVerificationProperties(
				true, true, 300L, 900L, 60L, 5, 10, "no-reply@ttagyulab.com", "약이음"
		);
		SmtpSignupVerificationMailSender sender = new SmtpSignupVerificationMailSender(mailSenderProvider, properties);

		assertThatThrownBy(() -> sender.sendVerificationCodeMail("ab@yakieum.com", "123456", 300L))
				.isInstanceOf(MailSendException.class);

		when(mailSenderProvider.getIfAvailable()).thenReturn(null);
		assertThatThrownBy(() -> sender.sendVerificationCodeMail("user@yakieum.com", "123456", 300L))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("JavaMailSender");
	}

	@Test
	@DisplayName("MockSignupVerificationMailSender는 예외 없이 마스킹된 요약 로그를 출력한다")
	void mockSignupVerificationMailSenderHandlesAllInputsSafely() {
		MockSignupVerificationMailSender mockSender = new MockSignupVerificationMailSender();

		assertThatCode(() -> mockSender.sendVerificationCodeMail("user@yakieum.com", "123456", 300L))
				.doesNotThrowAnyException();
		assertThatCode(() -> mockSender.sendVerificationCodeMail("ab@yakieum.com", null, 300L))
				.doesNotThrowAnyException();
		assertThatCode(() -> mockSender.sendVerificationCodeMail(null, "123456", 300L))
				.doesNotThrowAnyException();
	}

	private String extractPartText(Object content, String targetMimePrefix) throws Exception {
		if (content instanceof Multipart multipart) {
			for (int i = 0; i < multipart.getCount(); i++) {
				BodyPart bodyPart = multipart.getBodyPart(i);
				Object partContent = bodyPart.getContent();
				if (partContent instanceof Multipart) {
					String nested = extractPartText(partContent, targetMimePrefix);
					if (nested != null) {
						return nested;
					}
					continue;
				}
				String contentType = bodyPart.getContentType();
				if (contentType != null && contentType.toLowerCase().startsWith(targetMimePrefix)) {
					return String.valueOf(partContent);
				}
			}
		}
		return null;
	}
}
