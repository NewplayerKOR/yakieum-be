package com.yakieum.domain.user.service;

import com.yakieum.domain.user.config.PasswordResetProperties;
import jakarta.annotation.PostConstruct;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * {@code yakieum.password-reset.mail-enabled=true} 설정 시 활성화되는 운영 SMTP 비밀번호 재설정 메일 발송기다.
 * {@code spring.mail.*}에 구성된 UTF-8 인코딩, SMTP 타임아웃(연결·읽기·쓰기 기본 5초), STARTTLS 필수 정책이 적용된
 * {@link JavaMailSender}로 HTML + Plain-Text 멀티파트 메일을 발송한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "yakieum.password-reset", name = "mail-enabled", havingValue = "true")
public class SmtpPasswordResetMailSender implements PasswordResetMailSender {

	private static final String MAIL_SUBJECT = "[약이음] 비밀번호 재설정 안내";

	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final PasswordResetProperties properties;

	/**
	 * 애플리케이션 기동 시 {@link JavaMailSender} 빈, SMTP 호스트({@code SPRING_MAIL_HOST}), 발신 주소 형식을 Fail-Fast 검증한다.
	 * 메일 설정이 누락된 채 운영 서버가 기동되어 런타임 발송 시점에 뒤늦게 장애가 나는 상황을 차단한다.
	 */
	@PostConstruct
	void validateConfiguration() {
		JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
		if (mailSender == null) {
			log.error("SMTP 비밀번호 재설정 메일 발송이 활성화되었으나 JavaMailSender 빈이 구성되지 않았습니다.");
			throw new IllegalStateException("JavaMailSender is not configured");
		}
		if (mailSender instanceof JavaMailSenderImpl senderImpl) {
			String host = senderImpl.getHost();
			if (host == null || host.isBlank()) {
				log.error("SMTP 비밀번호 재설정 메일 발송이 활성화되었으나 SPRING_MAIL_HOST가 설정되지 않았습니다.");
				throw new IllegalStateException("SMTP mail host is not configured");
			}
		}
		String mailFrom = properties.resolvedMailFrom();
		if (!mailFrom.contains("@")) {
			log.error("유효하지 않은 비밀번호 재설정 발신 이메일 주소입니다: {}", maskEmail(mailFrom));
			throw new IllegalStateException("Invalid password reset mailFrom address");
		}
		log.info(
				"SMTP 비밀번호 재설정 메일 발송기가 활성화되었습니다. fromName={}, from={}",
				properties.resolvedMailFromName(),
				maskEmail(mailFrom)
		);
	}

	/**
	 * 재설정 베이스 URL에 1회용 {@code token} 쿼리 파라미터를 결합하고 UTF-8 멀티파트(Plain-Text + HTML) 메일을 발송한다.
	 * MIME 구성 실패는 {@link MailPreparationException}으로 감싸고 SMTP 전송 오류({@link MailException})는 그대로 전파해
	 * 상위 서비스가 미전송 토큰을 정리하도록 유도한다.
	 */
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

		try {
			MimeMessage mimeMessage = mailSender.createMimeMessage();
			// HTML 렌더링을 지원하지 않는 메일 클라이언트를 위해 multipart=true로 Plain-Text와 HTML 본문을 함께 첨부한다.
			MimeMessageHelper helper = new MimeMessageHelper(
					mimeMessage,
					true,
					StandardCharsets.UTF_8.name()
			);
			helper.setFrom(properties.resolvedMailFrom(), properties.resolvedMailFromName());
			helper.setTo(toEmail);
			helper.setSubject(MAIL_SUBJECT);
			helper.setText(
					buildPlainTextBody(userName, resetLink, ttlMinutes),
					buildHtmlBody(userName, resetLink, ttlMinutes)
			);
			mailSender.send(mimeMessage);
		} catch (MessagingException | UnsupportedEncodingException ex) {
			log.error("비밀번호 재설정 SMTP 메일 구성에 실패했습니다. to={}", maskEmail(toEmail), ex);
			throw new MailPreparationException("비밀번호 재설정 메일 구성에 실패했습니다.", ex);
		} catch (MailException ex) {
			log.error("비밀번호 재설정 SMTP 메일 전송에 실패했습니다. to={}", maskEmail(toEmail), ex);
			throw ex;
		}
	}

	private String buildPlainTextBody(String userName, String resetLink, long ttlMinutes) {
		String safeName = resolveSafeName(userName);
		return safeName + "님, 안녕하세요.\n\n"
				+ "아래 링크를 통해 약이음(yakieum) 비밀번호를 재설정할 수 있습니다.\n"
				+ resetLink + "\n\n"
				+ "본 링크는 발송 시점으로부터 " + ttlMinutes + "분간 유효하며 1회만 사용할 수 있습니다.\n"
				+ "본인이 요청하지 않은 경우 이 메일을 무시하셔도 됩니다.";
	}

	/**
	 * HTML 삽입을 방지하기 위해 회원 이름과 링크를 이스케이프한 반응형 HTML 본문을 생성한다.
	 */
	private String buildHtmlBody(String userName, String resetLink, long ttlMinutes) {
		String escapedName = HtmlUtils.htmlEscape(resolveSafeName(userName));
		String escapedLink = HtmlUtils.htmlEscape(resetLink);
		return """
				<!DOCTYPE html>
				<html lang="ko">
				<head>
				  <meta charset="UTF-8">
				  <meta name="viewport" content="width=device-width, initial-scale=1.0">
				  <title>[약이음] 비밀번호 재설정 안내</title>
				</head>
				<body style="margin:0;padding:24px;background-color:#f8fafc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Noto Sans KR',sans-serif;color:#1e293b;">
				  <div style="max-width:520px;margin:0 auto;background-color:#ffffff;border:1px solid #e2e8f0;border-radius:12px;padding:32px;">
				    <h1 style="margin:0 0 16px;font-size:20px;color:#0f172a;">약이음 (yakieum) 비밀번호 재설정</h1>
				    <p style="margin:0 0 16px;font-size:15px;line-height:1.6;">%s님, 안녕하세요.</p>
				    <p style="margin:0 0 24px;font-size:15px;line-height:1.6;">아래 버튼을 눌러 약이음(yakieum) 계정의 새 비밀번호를 설정해 주세요.</p>
				    <p style="margin:0 0 24px;text-align:center;">
				      <a href="%s" style="display:inline-block;padding:12px 24px;background-color:#2563eb;color:#ffffff;text-decoration:none;border-radius:8px;font-weight:600;font-size:15px;">비밀번호 재설정하기</a>
				    </p>
				    <p style="margin:0 0 12px;font-size:13px;line-height:1.6;color:#475569;">버튼이 동작하지 않으면 아래 주소를 브라우저에 직접 붙여넣어 주세요:</p>
				    <p style="margin:0 0 20px;font-size:12px;line-height:1.5;word-break:break-all;color:#334155;">%s</p>
				    <hr style="border:none;border-top:1px solid #e2e8f0;margin:20px 0;">
				    <p style="margin:0;font-size:12px;line-height:1.6;color:#64748b;">
				      본 링크는 발송 시점으로부터 <strong>%d분간</strong> 유효하며 1회만 사용할 수 있습니다.<br>
				      본인이 요청하지 않은 경우 이 메일을 무시하셔도 됩니다.
				    </p>
				  </div>
				</body>
				</html>
				""".formatted(escapedName, escapedLink, escapedLink, ttlMinutes);
	}

	private String resolveSafeName(String userName) {
		return (userName == null || userName.isBlank()) ? "회원" : userName.trim();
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
