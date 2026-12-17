package com.yakieum.global.storage;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Cloudflare R2 오브젝트 스토리지 설정 프로퍼티({@link R2StorageProperties})를 Spring 빈으로 활성화한다.
 */
@Configuration
@EnableConfigurationProperties(R2StorageProperties.class)
public class StorageConfig {
}
