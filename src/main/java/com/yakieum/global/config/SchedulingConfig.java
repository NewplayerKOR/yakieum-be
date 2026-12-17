package com.yakieum.global.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 프로세스 내 Spring {@code @Scheduled} 백그라운드 스케줄러를 조건부로 활성화한다.
 * {@code local} 환경에서는 기본 활성화하며, {@code test} 프로파일에서는 테스트 비결정성을 막기 위해,
 * {@code prod} 프로파일에서는 Cloud Run 무상태 인스턴스 대신 외부 GCP Cloud Scheduler가
 * {@code /api/internal/scheduler/**}를 호출하도록 {@code yakieum.scheduling.enabled=false}로 비활성화한다.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "yakieum.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
