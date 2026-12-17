package com.yakieum.global.config;

import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * JPA Auditing을 활성화하고 {@link OffsetDateTime} 기반 감사 시각 공급자를 등록한다.
 * Spring Data JPA의 기본 {@link DateTimeProvider}는 {@code LocalDateTime}을 반환하므로,
 * {@code BaseTimeEntity}의 {@link OffsetDateTime} 필드를 정상 기록하기 위해 커스텀 공급자를 지정한다.
 */
@Configuration
@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
public class JpaConfig {

	/**
	 * JPA Auditing이 엔티티 생성·수정 시각을 기록할 때 사용할 현재 {@link OffsetDateTime}을 공급한다.
	 *
	 * @return 호출 시점의 {@link OffsetDateTime#now()}를 반환하는 {@link DateTimeProvider}
	 */
	@Bean
	public DateTimeProvider auditingDateTimeProvider() {
		return () -> Optional.of(OffsetDateTime.now());
	}
}
