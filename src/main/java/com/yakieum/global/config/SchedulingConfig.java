package com.yakieum.global.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 백그라운드 스케줄러 활성화 설정 (test 프로파일에서는 비활성화).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "phillog.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
