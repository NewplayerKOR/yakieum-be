package com.yakieum.domain.user.service;

import com.yakieum.domain.user.config.PasswordResetProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 운영 SMTP 활성화({@code phillog.password-reset.mail-enabled=true}) 시 실제 비밀번호 재설정 메일을 발송하는 구현체.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "phillog.password-reset", name = "mail-enabled", havingValue = "true")
public class SmtpPasswordResetMailSender implements PasswordResetMailSender {

	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final PasswordResetProperties properties;

	@Override
	public void sendPasswordResetMail(String toEmail, String userName, String resetToken, long ttlMinutes) {
		JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
		if (mailSender == null) {
			log.error("SMTP 비밀번호 재설정 메일 발송이 활성화되었으나 JavaMailSender 빈이 구성되지 않았습니다.");
			throw new IllegalStateException("JavaMailSender is not configured");
		}
		String resetLink = UriComponentsBuilder.fromUriString(properties.resolvedResetUrlBase())
				.queryParam("token", resetToken)
				.build()
				.toUriString();

		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(properties.resolvedMailFrom());
		message.setTo(toEmail);
		message.setSubject("[필로그] 비밀번호 재설정 안내");
		message.setText(buildBody(userName, resetLink, ttlMinutes));
		mailSender.send(message);
	}

	private String buildBody(String userName, String resetLink, long ttlMinutes) {
		String safeName = (userName == null || userName.isBlank()) ? "회원" : userName.trim();
		return safeName + "님, 안녕하세요.\n\n"
				+ "아래 링크를 통해 필로그(phill-log) 비밀번호를 재설정할 수 있습니다.\n"
				+ resetLink + "\n\n"
				+ "본 링크는 발송 시점으로부터 " + ttlMinutes + "분간 유효하며 1회만 사용할 수 있습니다.\n"
				+ "본인이 요청하지 않은 경우 이 메일을 무시하셔도 됩니다.";
	}
}
