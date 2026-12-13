package com.yakieum.domain.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yakieum.domain.user.config.PasswordResetProperties;
import com.yakieum.domain.user.config.SignupEmailVerificationProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * Cloud Run 비밀 볼륨(/secrets/.env[.properties])과 동일한 파일 import 경로에서
 * OS 환경변수 없이 application.yaml의 spring.mail 브리지·UTF-8 발신자 표시명·Fail-Fast 검증을 확인하는 통합 테스트.
 */
class SmtpMailPropertiesImportIntegrationTest {

	@TempDir
	Path tempDir;

	@Test
	@DisplayName("spring.config.import=file:.env[.properties] 경로만으로 JavaMailSender가 정상 바인딩되고 UTF-8 기본 발신자명(약이음)을 유지한다")
	void importsSmtpSettingsFromPropertiesFileAndResolvesUtf8DefaultFromName() throws Exception {
		Path envFile = tempDir.resolve("secrets.env");
		Files.writeString(
				envFile,
				"""
				PASSWORD_RESET_MAIL_ENABLED=true
				PASSWORD_RESET_TOKEN_TTL_MINUTES=15
				PASSWORD_RESET_URL_BASE=https://yakieum.ttagyulab.com/reset-password
				PASSWORD_RESET_MAIL_FROM=yakieum@mailsender.ttagyulab.com
				SPRING_MAIL_HOST=smtp.resend.com
				SPRING_MAIL_PORT=587
				SPRING_MAIL_USERNAME=resend
				SPRING_MAIL_PASSWORD=re_dummy_test_password
				SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true
				SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true
				SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED=true
				SPRING_MAIL_SMTP_CONNECTION_TIMEOUT_MS=5000
				SPRING_MAIL_SMTP_TIMEOUT_MS=5000
				SPRING_MAIL_SMTP_WRITE_TIMEOUT_MS=5000
				""",
				StandardCharsets.UTF_8
		);

		try (ConfigurableApplicationContext context = runWithImportedProperties(envFile)) {
			JavaMailSender mailSender = context.getBean(JavaMailSender.class);
			assertThat(mailSender).isInstanceOf(JavaMailSenderImpl.class);

			JavaMailSenderImpl senderImpl = (JavaMailSenderImpl) mailSender;
			assertThat(senderImpl.getHost()).isEqualTo("smtp.resend.com");
			assertThat(senderImpl.getPort()).isEqualTo(587);
			assertThat(senderImpl.getUsername()).isEqualTo("resend");
			assertThat(senderImpl.getPassword()).isEqualTo("re_dummy_test_password");
			assertThat(senderImpl.getDefaultEncoding()).isEqualTo("UTF-8");
			assertThat(senderImpl.getJavaMailProperties().getProperty("mail.smtp.auth")).isEqualTo("true");
			assertThat(senderImpl.getJavaMailProperties().getProperty("mail.smtp.starttls.enable")).isEqualTo("true");
			assertThat(senderImpl.getJavaMailProperties().getProperty("mail.smtp.starttls.required")).isEqualTo("true");
			assertThat(senderImpl.getJavaMailProperties().getProperty("mail.smtp.connectiontimeout")).isEqualTo("5000");
			assertThat(senderImpl.getJavaMailProperties().getProperty("mail.smtp.timeout")).isEqualTo("5000");
			assertThat(senderImpl.getJavaMailProperties().getProperty("mail.smtp.writetimeout")).isEqualTo("5000");

			assertThat(context.getBean(PasswordResetMailSender.class))
					.isInstanceOf(SmtpPasswordResetMailSender.class);
			assertThat(context.getBean(SignupVerificationMailSender.class))
					.isInstanceOf(SmtpSignupVerificationMailSender.class);

			PasswordResetProperties properties = context.getBean(PasswordResetProperties.class);
			assertThat(properties.resolvedMailFrom()).isEqualTo("yakieum@mailsender.ttagyulab.com");
			assertThat(properties.resolvedMailFromName()).isEqualTo("약이음");

			SignupEmailVerificationProperties verificationProperties =
					context.getBean(SignupEmailVerificationProperties.class);
			assertThat(verificationProperties.isRequired()).isFalse();
			assertThat(verificationProperties.isMailEnabled()).isTrue();
			assertThat(verificationProperties.resolvedMailFrom()).isEqualTo("yakieum@mailsender.ttagyulab.com");
			assertThat(verificationProperties.resolvedMailFromName()).isEqualTo("약이음");
			assertThat(context.getEnvironment().getProperty("management.health.mail.enabled")).isEqualTo("false");
		}
	}

	@Test
	@DisplayName(".properties 파일에서 유니코드 이스케이프(\\uXXXX)로 지정한 커스텀 한글 발신자 표시명이 깨짐 없이 디코딩된다")
	void decodesUnicodeEscapedKoreanFromNameInPropertiesFile() throws Exception {
		Path envFile = tempDir.resolve("secrets-unicode.env");
		Files.writeString(
				envFile,
				"""
				PASSWORD_RESET_MAIL_ENABLED=true
				PASSWORD_RESET_MAIL_FROM=yakieum@mailsender.ttagyulab.com
				PASSWORD_RESET_MAIL_FROM_NAME=\\uC57D\\uC774\\uC74C \\uC54C\\uB9BC
				SPRING_MAIL_HOST=smtp.resend.com
				SPRING_MAIL_PORT=587
				SPRING_MAIL_USERNAME=resend
				SPRING_MAIL_PASSWORD=re_dummy_test_password
				""",
				StandardCharsets.ISO_8859_1
		);

		try (ConfigurableApplicationContext context = runWithImportedProperties(envFile)) {
			PasswordResetProperties properties = context.getBean(PasswordResetProperties.class);
			assertThat(properties.resolvedMailFromName()).isEqualTo("약이음 알림");
			SignupEmailVerificationProperties verificationProperties =
					context.getBean(SignupEmailVerificationProperties.class);
			assertThat(verificationProperties.resolvedMailFromName()).isEqualTo("약이음 알림");
		}
	}

	@Test
	@DisplayName("PASSWORD_RESET_MAIL_ENABLED=true 상태에서 SPRING_MAIL_HOST가 누락되거나 공백이면 기동 시 IllegalStateException으로 Fail-Fast 차단한다")
	void failsFastWhenMailEnabledTrueButHostMissingOrBlank() throws Exception {
		Path missingHostFile = tempDir.resolve("secrets-missing-host.env");
		Files.writeString(
				missingHostFile,
				"""
				PASSWORD_RESET_MAIL_ENABLED=true
				PASSWORD_RESET_MAIL_FROM=yakieum@mailsender.ttagyulab.com
				""",
				StandardCharsets.UTF_8
		);

		assertThatThrownBy(() -> {
			try (ConfigurableApplicationContext ignored = runWithImportedProperties(missingHostFile)) {
				// fail-fast expected before startup completes
			}
		})
				.rootCause()
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SMTP mail host is not configured");

		Path blankHostFile = tempDir.resolve("secrets-blank-host.env");
		Files.writeString(
				blankHostFile,
				"""
				PASSWORD_RESET_MAIL_ENABLED=true
				PASSWORD_RESET_MAIL_FROM=yakieum@mailsender.ttagyulab.com
				SPRING_MAIL_HOST=
				""",
				StandardCharsets.UTF_8
		);

		assertThatThrownBy(() -> {
			try (ConfigurableApplicationContext ignored = runWithImportedProperties(blankHostFile)) {
				// fail-fast expected before startup completes
			}
		})
				.rootCause()
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("SMTP mail host is not configured");
	}

	@Test
	@DisplayName("PASSWORD_RESET_MAIL_ENABLED=false이고 SPRING_MAIL_HOST가 없어도 정상 기동하며 MockPasswordResetMailSender가 활성화된다")
	void usesMockMailSenderWhenMailEnabledFalseWithoutSmtpHost() throws Exception {
		Path disabledFile = tempDir.resolve("secrets-mail-disabled.env");
		Files.writeString(
				disabledFile,
				"""
				PASSWORD_RESET_MAIL_ENABLED=false
				""",
				StandardCharsets.UTF_8
		);

		try (ConfigurableApplicationContext context = runWithImportedProperties(disabledFile)) {
			assertThat(context.getBean(PasswordResetMailSender.class))
					.isInstanceOf(MockPasswordResetMailSender.class);
			assertThat(context.getBeansOfType(SmtpPasswordResetMailSender.class)).isEmpty();
			assertThat(context.getBean(SignupVerificationMailSender.class))
					.isInstanceOf(MockSignupVerificationMailSender.class);
			assertThat(context.getBeansOfType(SmtpSignupVerificationMailSender.class)).isEmpty();
		}
	}

	@Test
	@DisplayName("prod 프로파일에서는 SIGNUP_EMAIL_VERIFICATION_REQUIRED 미설정 시에도 required=true가 기본 적용된다")
	void prodProfileEnablesSignupEmailVerificationRequiredByDefault() throws Exception {
		Path prodEnvFile = tempDir.resolve("secrets-prod.env");
		Files.writeString(
				prodEnvFile,
				"""
				PASSWORD_RESET_MAIL_ENABLED=true
				PASSWORD_RESET_MAIL_FROM=yakieum@mailsender.ttagyulab.com
				SPRING_MAIL_HOST=smtp.resend.com
				SPRING_MAIL_PORT=587
				SPRING_MAIL_USERNAME=resend
				SPRING_MAIL_PASSWORD=re_dummy_test_password
				""",
				StandardCharsets.UTF_8
		);

		try (ConfigurableApplicationContext context = runWithImportedProperties(prodEnvFile, "prod")) {
			SignupEmailVerificationProperties verificationProperties =
					context.getBean(SignupEmailVerificationProperties.class);
			assertThat(verificationProperties.isRequired()).isTrue();
			assertThat(verificationProperties.isMailEnabled()).isTrue();
			assertThat(verificationProperties.resolvedMailFrom()).isEqualTo("yakieum@mailsender.ttagyulab.com");
			assertThat(verificationProperties.resolvedMailFromName()).isEqualTo("약이음");
		}
	}

	private ConfigurableApplicationContext runWithImportedProperties(Path envFile) {
		return runWithImportedProperties(envFile, "test");
	}

	private ConfigurableApplicationContext runWithImportedProperties(Path envFile, String profile) {
		Path isolatedApplicationYaml = createIsolatedApplicationYaml();
		String normalizedYamlPath = isolatedApplicationYaml.toAbsolutePath().normalize().toString().replace('\\', '/');
		String normalizedEnvPath = envFile.toAbsolutePath().normalize().toString().replace('\\', '/');
		return new SpringApplicationBuilder(MailImportTestConfiguration.class)
				.web(WebApplicationType.NONE)
				.bannerMode(Banner.Mode.OFF)
				.run(
						"--spring.profiles.active=" + profile,
						"--spring.config.location=file:" + normalizedYamlPath,
						"--spring.config.import=file:" + normalizedEnvPath + "[.properties]"
				);
	}

	private Path createIsolatedApplicationYaml() {
		try {
			String yaml = Files.readString(Path.of("src/main/resources/application.yaml"), StandardCharsets.UTF_8);
			String nonexistentLocalEnv = tempDir.resolve("nonexistent-local.env")
					.toAbsolutePath()
					.normalize()
					.toString()
					.replace('\\', '/');
			String isolatedYaml = yaml.replace(
					"optional:file:.env[.properties]",
					"optional:file:" + nonexistentLocalEnv + "[.properties]"
			);
			Path target = tempDir.resolve("isolated-application.yaml");
			Files.writeString(target, isolatedYaml, StandardCharsets.UTF_8);
			return target;
		} catch (IOException ex) {
			throw new UncheckedIOException("테스트 격리용 application.yaml 생성에 실패했습니다.", ex);
		}
	}

	@Configuration(proxyBeanMethods = false)
	@ImportAutoConfiguration(MailSenderAutoConfiguration.class)
	@EnableConfigurationProperties({PasswordResetProperties.class, SignupEmailVerificationProperties.class})
	@Import({
			SmtpPasswordResetMailSender.class,
			MockPasswordResetMailSender.class,
			SmtpSignupVerificationMailSender.class,
			MockSignupVerificationMailSender.class
	})
	static class MailImportTestConfiguration {
	}
}
