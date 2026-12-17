package com.yakieum.domain.user.service;

import com.yakieum.domain.user.config.SignupEmailVerificationProperties;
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

/**
 * {@code yakieum.email-verification.mail-enabled=true} 설정 시 활성화되는 운영 SMTP 회원가입 인증코드 메일 발송기다.
 * {@code spring.mail.*}에 구성된 UTF-8 인코딩, SMTP 타임아웃(연결·읽기·쓰기 기본 5초), STARTTLS 필수 정책이 적용된
 * 기존 {@link JavaMailSender}를 재사용해 HTML + Plain-Text 멀티파트 메일을 발송한다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "yakieum.email-verification", name = "mail-enabled", havingValue = "true")
public class SmtpSignupVerificationMailSender implements SignupVerificationMailSender {

	private static final String MAIL_SUBJECT = "[약이음] 회원가입 이메일 인증코드 안내";

	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final SignupEmailVerificationProperties properties;

	/**
	 * 애플리케이션 기동 시 {@link JavaMailSender} 빈, SMTP 호스트({@code SPRING_MAIL_HOST}), 발신 주소 형식을 Fail-Fast 검증한다.
	 * 메일 설정 누락으로 운영 기동 이후 회원가입 인증 메일이 실패하는 상황을 사전에 차단한다.
	 */
	@PostConstruct
	void validateConfiguration() {
		JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
		if (mailSender == null) {
			log.error("SMTP 회원가입 인증 메일 발송이 활성화되었으나 JavaMailSender 빈이 구성되지 않았습니다.");
			throw new IllegalStateException("JavaMailSender is not configured");
		}
		if (mailSender instanceof JavaMailSenderImpl senderImpl) {
			String host = senderImpl.getHost();
			if (host == null || host.isBlank()) {
				log.error("SMTP 회원가입 인증 메일 발송이 활성화되었으나 SPRING_MAIL_HOST가 설정되지 않았습니다.");
				throw new IllegalStateException("SMTP mail host is not configured");
			}
		}
		String mailFrom = properties.resolvedMailFrom();
		if (!mailFrom.contains("@")) {
			log.error("유효하지 않은 회원가입 인증 메일 발신 주소입니다: {}", maskEmail(mailFrom));
			throw new IllegalStateException("Invalid email verification mailFrom address");
		}
		log.info(
				"SMTP 회원가입 인증 메일 발송기가 활성화되었습니다. fromName={}, from={}",
				properties.resolvedMailFromName(),
				maskEmail(mailFrom)
		);
	}

	/**
	 * 6자리 OTP와 유효 시간 안내를 담은 UTF-8 멀티파트(Plain-Text + HTML) 메일을 발송한다.
	 * MIME 구성 실패는 {@link MailPreparationException}으로 감싸고 SMTP 전송 오류({@link MailException})는 그대로 전파해
	 * 상위 서비스가 선점한 Redis 키(코드·쿨다운·일일 카운터)를 보상 롤백하도록 유도한다.
	 */
	@Override
	public void sendVerificationCodeMail(String toEmail, String verificationCode, long ttlSeconds) {
		JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
		if (mailSender == null) {
			log.error("SMTP 회원가입 인증 메일 발송이 활성화되었으나 JavaMailSender 빈이 구성되지 않았습니다.");
			throw new IllegalStateException("JavaMailSender is not configured");
		}

		String validityLabel = formatValidityLabel(ttlSeconds);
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
					buildPlainTextBody(verificationCode, validityLabel),
					buildHtmlBody(verificationCode, validityLabel)
			);
			mailSender.send(mimeMessage);
		} catch (MessagingException | UnsupportedEncodingException ex) {
			log.error("회원가입 인증 SMTP 메일 구성에 실패했습니다. to={}", maskEmail(toEmail), ex);
			throw new MailPreparationException("회원가입 인증 메일 구성에 실패했습니다.", ex);
		} catch (MailException ex) {
			log.error("회원가입 인증 SMTP 메일 전송에 실패했습니다. to={}", maskEmail(toEmail), ex);
			throw ex;
		}
	}

	private String buildPlainTextBody(String verificationCode, String validityLabel) {
		return "안녕하세요, 약이음(yakieum)입니다.\n\n"
				+ "회원가입을 완료하려면 아래 6자리 인증코드를 입력해 주세요.\n\n"
				+ "인증코드: " + verificationCode + "\n\n"
				+ "본 인증코드는 발송 시점으로부터 " + validityLabel + "간 유효하며, 5회 이상 오입력 시 즉시 만료됩니다.\n"
				+ "본인이 요청하지 않은 경우 이 메일을 무시하셔도 됩니다.";
	}

	/**
	 * HTML 삽입을 방지하기 위해 인증코드와 유효 시간 문자열을 이스케이프해 고정폭 강조 블록 HTML 본문을 생성한다.
	 */
	private String buildHtmlBody(String verificationCode, String validityLabel) {
		String escapedCode = HtmlUtils.htmlEscape(verificationCode == null ? "" : verificationCode);
		String escapedValidity = HtmlUtils.htmlEscape(validityLabel);
		return """
				<!DOCTYPE html>
				<html lang="ko">
				<head>
				  <meta charset="UTF-8">
				  <meta name="viewport" content="width=device-width, initial-scale=1.0">
				  <title>[약이음] 회원가입 이메일 인증코드 안내</title>
				</head>
				<body style="margin:0;padding:24px;background-color:#f8fafc;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Noto Sans KR',sans-serif;color:#1e293b;">
				  <div style="max-width:520px;margin:0 auto;background-color:#ffffff;border:1px solid #e2e8f0;border-radius:12px;padding:32px;">
				    <h1 style="margin:0 0 16px;font-size:20px;color:#0f172a;">약이음 (yakieum) 이메일 인증</h1>
				    <p style="margin:0 0 16px;font-size:15px;line-height:1.6;">안녕하세요, 약이음(yakieum)입니다.</p>
				    <p style="margin:0 0 24px;font-size:15px;line-height:1.6;">회원가입을 계속하려면 아래 6자리 인증코드를 화면에 입력해 주세요.</p>
				    <div style="margin:0 0 24px;padding:20px;background-color:#f1f5f9;border-radius:10px;text-align:center;">
				      <span style="font-family:ui-monospace,SFMono-Regular,Menlo,Monaco,Consolas,monospace;font-size:32px;font-weight:700;letter-spacing:8px;color:#2563eb;">%s</span>
				    </div>
				    <hr style="border:none;border-top:1px solid #e2e8f0;margin:20px 0;">
				    <p style="margin:0;font-size:12px;line-height:1.6;color:#64748b;">
				      본 인증코드는 발송 시점으로부터 <strong>%s간</strong> 유효하며, 5회 이상 오입력 시 즉시 만료됩니다.<br>
				      본인이 요청하지 않은 경우 이 메일을 무시하셔도 됩니다.
				    </p>
				  </div>
				</body>
				</html>
				""".formatted(escapedCode, escapedValidity);
	}

	/**
	 * 유효 시간(초)을 사용자 안내 문구로 변환한다(60초로 나누어떨어지면 분 단위, 그 외에는 초 단위로 표기한다).
	 */
	private String formatValidityLabel(long ttlSeconds) {
		if (ttlSeconds >= 60L && ttlSeconds % 60L == 0L) {
			return (ttlSeconds / 60L) + "분";
		}
		return ttlSeconds + "초";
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
