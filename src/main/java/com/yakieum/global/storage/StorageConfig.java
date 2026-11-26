package com.yakieum.global.storage;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 오브젝트 스토리지(Cloudflare R2) 프로퍼티 활성화 설정.
 */
@Configuration
@EnableConfigurationProperties(R2StorageProperties.class)
public class StorageConfig {
}
