package com.yakieum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yakieum.domain.user.config.PasswordResetProperties;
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
 * SmtpPasswordResetMailSender 단위 테스트 (UTF-8 HTML+Plain-Text 멀티파트, 표시명, XSS 이스케이프, 기동 검증).
 */
@ExtendWith(MockitoExtension.class)
class SmtpPasswordResetMailSenderTest {

	@Mock
	private ObjectProvider<JavaMailSender> mailSenderProvider;

	@Mock
	private JavaMailSender javaMailSender;

	@Test
	@DisplayName("SMTP 발송 시 UTF-8 HTML+Plain-Text 멀티파트, 발신자 표시명(약이음), 브랜드 제목·링크를 구성한다")
	void sendPasswordResetMailBuildsMultipartHtmlAndTextMessage() throws Exception {
		JavaMailSenderImpl mimeFactory = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		when(javaMailSender.createMimeMessage()).thenReturn(mimeFactory.createMimeMessage());

		PasswordResetProperties properties = new PasswordResetProperties(
				true,
				15L,
				"https://yakieum.ttagyulab.com/reset-password",
				null,
				null
		);
		SmtpPasswordResetMailSender sender = new SmtpPasswordResetMailSender(mailSenderProvider, properties);

		sender.sendPasswordResetMail("user@yakieum.com", "홍길동", "reset-token-123", 15L);

		ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
		verify(javaMailSender).send(captor.capture());

		MimeMessage sent = captor.getValue();
		sent.saveChanges();
		InternetAddress from = (InternetAddress) sent.getFrom()[0];
		assertThat(from.getAddress()).isEqualTo("no-reply@yakieum.com");
		assertThat(from.getPersonal()).isEqualTo("약이음");
		assertThat(sent.getAllRecipients()).hasSize(1);
		assertThat(((InternetAddress) sent.getAllRecipients()[0]).getAddress()).isEqualTo("user@yakieum.com");
		assertThat(sent.getSubject()).isEqualTo("[약이음] 비밀번호 재설정 안내");

		String plainText = extractPartText(sent.getContent(), "text/plain");
		String htmlText = extractPartText(sent.getContent(), "text/html");

		assertThat(plainText)
				.contains("홍길동님, 안녕하세요.")
				.contains("약이음(yakieum) 비밀번호를 재설정할 수 있습니다.")
				.contains("https://yakieum.ttagyulab.com/reset-password?token=reset-token-123")
				.contains("15분간 유효");
		assertThat(htmlText)
				.contains("홍길동님, 안녕하세요.")
				.contains("href=\"https://yakieum.ttagyulab.com/reset-password?token=reset-token-123\"")
				.contains("비밀번호 재설정하기")
				.contains("15분간");
	}

	@Test
	@DisplayName("사용자 이름의 HTML 특수문자를 이스케이프하고 공백 이름은 기본 호칭(회원)으로 치환한다")
	void sendPasswordResetMailEscapesHtmlAndHandlesBlankName() throws Exception {
		JavaMailSenderImpl mimeFactory = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		when(javaMailSender.createMimeMessage())
				.thenAnswer(invocation -> mimeFactory.createMimeMessage());

		PasswordResetProperties properties = new PasswordResetProperties(
				true,
				15L,
				null,
				"no-reply@ttagyulab.com",
				"약이음 알림"
		);
		SmtpPasswordResetMailSender sender = new SmtpPasswordResetMailSender(mailSenderProvider, properties);

		sender.sendPasswordResetMail("xss@yakieum.com", "<script>alert('xss')</script>", "tok-xss", 15L);
		sender.sendPasswordResetMail("blank@yakieum.com", "   ", "tok-99", 15L);

		ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
		verify(javaMailSender, org.mockito.Mockito.times(2)).send(captor.capture());

		MimeMessage xssMessage = captor.getAllValues().get(0);
		xssMessage.saveChanges();
		String xssHtml = extractPartText(xssMessage.getContent(), "text/html");
		assertThat(xssHtml)
				.contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;님, 안녕하세요.")
				.doesNotContain("<script>")
				.contains("http://localhost:5173/reset-password?token=tok-xss");

		MimeMessage blankMessage = captor.getAllValues().get(1);
		blankMessage.saveChanges();
		InternetAddress from = (InternetAddress) blankMessage.getFrom()[0];
		assertThat(from.getAddress()).isEqualTo("no-reply@ttagyulab.com");
		assertThat(from.getPersonal()).isEqualTo("약이음 알림");
		assertThat(extractPartText(blankMessage.getContent(), "text/plain")).startsWith("회원님, 안녕하세요.");
	}

	@Test
	@DisplayName("기동 시점 validateConfiguration은 JavaMailSender·호스트·발신 주소 누락 시 Fail-Fast 예외를 던진다")
	void validateConfigurationFailsFastOnInvalidSetup() {
		PasswordResetProperties validProps = new PasswordResetProperties(
				true,
				15L,
				"https://yakieum.ttagyulab.com/reset-password",
				"no-reply@ttagyulab.com",
				"약이음"
		);
		SmtpPasswordResetMailSender sender = new SmtpPasswordResetMailSender(mailSenderProvider, validProps);

		// 1. JavaMailSender 미구성
		when(mailSenderProvider.getIfAvailable()).thenReturn(null);
		assertThatThrownBy(sender::validateConfiguration)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("JavaMailSender");

		// 2. JavaMailSenderImpl 호스트 누락
		JavaMailSenderImpl hostMissing = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(hostMissing);
		assertThatThrownBy(sender::validateConfiguration)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("host");

		// 3. 잘못된 발신 이메일 주소
		JavaMailSenderImpl validImpl = new JavaMailSenderImpl();
		validImpl.setHost("smtp.resend.com");
		when(mailSenderProvider.getIfAvailable()).thenReturn(validImpl);
		PasswordResetProperties invalidFromProps = new PasswordResetProperties(
				true,
				15L,
				"https://yakieum.ttagyulab.com/reset-password",
				"invalid-email-address",
				"약이음"
		);
		SmtpPasswordResetMailSender invalidFromSender = new SmtpPasswordResetMailSender(
				mailSenderProvider,
				invalidFromProps
		);
		assertThatThrownBy(invalidFromSender::validateConfiguration)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("mailFrom");

		// 4. 정상 구성 시 통과
		assertThatCode(sender::validateConfiguration).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("SMTP 전송 중 MailException 발생 시 예외를 상위로 전파하고 JavaMailSender 누락 시 IllegalStateException을 던진다")
	void sendPasswordResetMailPropagatesMailExceptionAndHandlesMissingSender() {
		JavaMailSenderImpl mimeFactory = new JavaMailSenderImpl();
		when(mailSenderProvider.getIfAvailable()).thenReturn(javaMailSender);
		when(javaMailSender.createMimeMessage()).thenReturn(mimeFactory.createMimeMessage());
		doThrow(new MailSendException("SMTP timeout")).when(javaMailSender).send(any(MimeMessage.class));

		PasswordResetProperties properties = new PasswordResetProperties(
				true,
				15L,
				"https://yakieum.ttagyulab.com/reset-password",
				"no-reply@ttagyulab.com",
				"약이음"
		);
		SmtpPasswordResetMailSender sender = new SmtpPasswordResetMailSender(mailSenderProvider, properties);

		assertThatThrownBy(() -> sender.sendPasswordResetMail("ab@yakieum.com", "테스터", "tok-err", 15L))
				.isInstanceOf(MailSendException.class);

		when(mailSenderProvider.getIfAvailable()).thenReturn(null);
		assertThatThrownBy(() -> sender.sendPasswordResetMail("user@yakieum.com", "테스터", "tok-err", 15L))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("JavaMailSender");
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
